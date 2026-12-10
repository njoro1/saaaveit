package io.saaaveit.app.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.db.HistoryEntity
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.data.repository.HistoryRepository
import io.saaaveit.app.domain.model.FailureCode
import io.saaaveit.app.domain.model.JobKind
import io.saaaveit.app.domain.model.LegOutcome
import io.saaaveit.app.domain.model.LegResult
import io.saaaveit.app.domain.model.SubtitleKind
import io.saaaveit.app.domain.model.SubtitleRequest
import io.saaaveit.app.domain.model.VideoRequest
import io.saaaveit.app.engine.MediaEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Constructor bundle for the test-only (non-Hilt) factory constructor. */
data class WorkerDeps(
    val repository: DownloadRepository,
    val history: HistoryRepository,
    val engine: MediaEngine,
    val saf: SafCopy,
    val notifier: Notifier,
    val io: CoroutineDispatcher,
    val clock: WorkClock,
)

/**
 * The single serialised download lane (plan §7).
 *
 * One job at a time from Room, video leg then subtitle leg. A failed video leg
 * never suppresses the subtitle leg; SAF publication and the per-leg outcome
 * are persisted before the next leg starts. `cancelUniqueWork` sets `isStopped`,
 * which is the cancel predicate handed to the engine, and every database write
 * runs on [NonCancellable] so a cancelled leg still records its outcome.
 */
@HiltWorker
class DownloadQueueWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val repository: DownloadRepository,
        private val history: HistoryRepository,
        private val engine: MediaEngine,
        private val saf: SafCopy,
        private val notifier: Notifier,
        @IoDispatcher private val io: CoroutineDispatcher,
        private val clock: WorkClock,
    ) : CoroutineWorker(context, params) {
        /** Test constructor: distinct signature so Hilt's assisted one stays unique. */
        constructor(
            context: Context,
            params: WorkerParameters,
            deps: WorkerDeps,
        ) : this(
            context,
            params,
            deps.repository,
            deps.history,
            deps.engine,
            deps.saf,
            deps.notifier,
            deps.io,
            deps.clock,
        )

        @Suppress("TooGenericExceptionCaught")
        override suspend fun doWork(): Result =
            withContext(io) {
                try {
                    // Process death leaves a RUNNING row behind. Room is the source of
                    // truth: requeue it and resume only the legs that did not save.
                    recoverStaleRunning()
                    while (!isStopped) {
                        val next = repository.nextQueued() ?: break
                        runJob(next)
                    }
                    Result.success()
                } catch (cancelled: CancellationException) {
                    Result.success()
                } catch (error: Throwable) {
                    Result.failure()
                }
            }

        private suspend fun recoverStaleRunning() {
            val stale =
                repository.observeJobs().first()
                    .filter { it.state == DownloadJobEntity.STATE_RUNNING }
            for (job in stale) {
                persist(
                    job.copy(
                        state = DownloadJobEntity.STATE_QUEUED,
                        stage = DownloadJobEntity.STAGE_PREPARING,
                    ),
                )
            }
        }

        private suspend fun runJob(seed: DownloadJobEntity) {
            val wantVideo = seed.kind == JobKind.VIDEO.wireValue
            val wantSubtitle =
                (seed.subtitleLegWanted || seed.kind == JobKind.SUBTITLE.wireValue) &&
                    seed.subtitleLang.isNotBlank()

            var job =
                seed.copy(
                    state = DownloadJobEntity.STATE_RUNNING,
                    stage = DownloadJobEntity.STAGE_PREPARING,
                    progress = seed.progress,
                    videoOutcome = if (wantVideo) seed.videoOutcome else LegOutcome.SKIPPED.wireValue,
                    subtitleOutcome = if (wantSubtitle) seed.subtitleOutcome else LegOutcome.SKIPPED.wireValue,
                    error = "",
                )
            persist(job)
            foreground(job)

            val staging = File(applicationContext.filesDir, "staging/${job.id}").also { it.mkdirs() }

            if (wantVideo && job.videoOutcome != LegOutcome.OK.wireValue) {
                job = runVideoLeg(job, staging)
                // A cancelled video leg ends this job; a failed one does not.
                if (isStopped || job.videoOutcome == LegOutcome.CANCELLED.wireValue) {
                    if (wantSubtitle && job.subtitleOutcome != LegOutcome.OK.wireValue) {
                        job = job.copy(subtitleOutcome = LegOutcome.CANCELLED.wireValue)
                    }
                    finish(job, staging)
                    return
                }
            }

            if (wantSubtitle && job.subtitleOutcome != LegOutcome.OK.wireValue) {
                job =
                    job.copy(
                        stage = DownloadJobEntity.STAGE_SUBTITLE,
                        progress = maxOf(job.progress, ProgressMapper.SUBTITLE_ENTRY_PERCENT),
                    )
                persist(job)
                foreground(job)
                job = runSubtitleLeg(job, staging)
            }

            finish(job, staging)
        }

        private suspend fun runVideoLeg(
            seed: DownloadJobEntity,
            staging: File,
        ): DownloadJobEntity =
            coroutineScope {
                var job = seed.copy(stage = DownloadJobEntity.STAGE_VIDEO)
                // The engine callbacks are plain (non-suspend) function types, so they
                // publish snapshots to a collector that owns the Room writes.
                val snapshots = Channel<DownloadJobEntity>(Channel.UNLIMITED)
                val collector =
                    launch {
                        for (snapshot in snapshots) {
                            persist(snapshot)
                            foreground(snapshot)
                        }
                    }
                snapshots.send(job)
                val request =
                    VideoRequest(
                        url = job.url,
                        formatKey = job.formatKey,
                        stagingDir = staging.absolutePath,
                        outBaseName = job.outBaseName,
                        expectJson = job.expectJson,
                        formatLabel = job.formatLabel,
                    )
                val result =
                    try {
                        engine.downloadVideo(
                            request,
                            onLine = { line ->
                                job = onLine(job, line)
                                snapshots.trySend(job)
                            },
                            onPercent = { raw ->
                                val mapped =
                                    ProgressMapper.monotonic(
                                        job.progress,
                                        ProgressMapper.videoPercent(raw, job.subtitleLegWanted),
                                    )
                                if (mapped != job.progress) {
                                    job = job.copy(progress = mapped)
                                    snapshots.trySend(job)
                                }
                            },
                            cancel = { isStopped },
                        )
                    } catch (cancelled: CancellationException) {
                        LegResult.Cancelled
                    } catch (error: Throwable) {
                        LegResult.Error(FailureCode.other, error.message ?: "The video leg failed.")
                    }
                snapshots.close()
                collector.join()

                val next =
                    when (result) {
                        is LegResult.Ok -> publishVideo(job, result.path)
                        LegResult.Cancelled ->
                            job.copy(
                                videoOutcome = LegOutcome.CANCELLED.wireValue,
                                statusLog = append(job.statusLog, "[canceled] video download stopped.\n"),
                            )
                        is LegResult.Error ->
                            job.copy(
                                videoOutcome = LegOutcome.FAILED.wireValue,
                                error = "${result.code.name}: ${result.message}",
                                statusLog = append(job.statusLog, "[error] ${result.message}\n"),
                            )
                    }
                persist(next)
                next
            }

        private suspend fun runSubtitleLeg(
            seed: DownloadJobEntity,
            staging: File,
        ): DownloadJobEntity =
            coroutineScope {
                var job = seed
                val kind =
                    SubtitleKind.values()
                        .firstOrNull { it.wireValue == job.subtitleKind } ?: SubtitleKind.MANUAL
                val snapshots = Channel<DownloadJobEntity>(Channel.UNLIMITED)
                val collector =
                    launch {
                        for (snapshot in snapshots) {
                            persist(snapshot)
                            foreground(snapshot)
                        }
                    }
                val request =
                    SubtitleRequest(
                        url = job.url,
                        code = job.subtitleLang,
                        kind = kind,
                        stagingDir = staging.absolutePath,
                        outBaseName = job.outBaseName,
                        subtitleLabel = job.subtitleLabel,
                    )
                val result =
                    try {
                        engine.downloadSubtitle(
                            request,
                            onLine = { line ->
                                job = onLine(job, line)
                                snapshots.trySend(job)
                            },
                            cancel = { isStopped },
                        )
                    } catch (cancelled: CancellationException) {
                        LegResult.Cancelled
                    } catch (error: Throwable) {
                        LegResult.Error(FailureCode.other, error.message ?: "The subtitle leg failed.")
                    }
                snapshots.close()
                collector.join()

                val next =
                    when (result) {
                        is LegResult.Ok -> publishSubtitle(job, result.path)
                        LegResult.Cancelled ->
                            job.copy(
                                subtitleOutcome = LegOutcome.CANCELLED.wireValue,
                                statusLog = append(job.statusLog, "[canceled] subtitle download stopped.\n"),
                            )
                        is LegResult.Error ->
                            job.copy(
                                subtitleOutcome = LegOutcome.FAILED.wireValue,
                                error = "${result.code.name}: ${result.message}",
                                statusLog = append(job.statusLog, "[error] ${result.message}\n"),
                            )
                    }
                persist(next)
                next
            }

        private suspend fun publishVideo(
            job: DownloadJobEntity,
            path: String,
        ): DownloadJobEntity {
            val staged = File(path)
            val copied =
                saf.copy(
                    SafCopyRequest(
                        stagedFile = staged,
                        treeUri = job.saveTreeUri,
                        displayName = staged.name,
                        mimeType = SafCopy.mimeTypeFor(staged.name),
                    ),
                )
            val next =
                when (copied) {
                    is SafCopyResult.Saved -> {
                        recordHistory(job, copied, JobKind.VIDEO.wireValue, job.formatLabel)
                        job.copy(
                            videoOutcome = LegOutcome.OK.wireValue,
                            savedVideoUri = copied.uri,
                            progress = ProgressMapper.afterVideoOk(job.subtitleLegWanted),
                            statusLog = append(job.statusLog, "[ok] saved video: ${copied.uri}\n"),
                        )
                    }
                    is SafCopyResult.NeedsRepick ->
                        job.copy(
                            videoOutcome = LegOutcome.FAILED.wireValue,
                            error = SafCopy.REPICK_REQUIRED,
                            statusLog = append(job.statusLog, "[error] ${copied.message}\n"),
                        )
                    is SafCopyResult.Failed ->
                        job.copy(
                            videoOutcome = LegOutcome.FAILED.wireValue,
                            error = copied.message,
                            statusLog = append(job.statusLog, "[error] ${copied.message}\n"),
                        )
                }
            persist(next)
            return next
        }

        private suspend fun publishSubtitle(
            job: DownloadJobEntity,
            path: String,
        ): DownloadJobEntity {
            val staged = File(path)
            val copied =
                saf.copy(
                    SafCopyRequest(
                        stagedFile = staged,
                        treeUri = job.saveTreeUri,
                        displayName = staged.name,
                        mimeType = SafCopy.mimeTypeFor(staged.name),
                    ),
                )
            val next =
                when (copied) {
                    is SafCopyResult.Saved -> {
                        recordHistory(job, copied, "subtitle", job.subtitleLabel)
                        job.copy(
                            subtitleOutcome = LegOutcome.OK.wireValue,
                            savedSubtitleUri = copied.uri,
                            progress = ProgressMapper.SUBTITLE_ENTRY_PERCENT,
                            statusLog = append(job.statusLog, "[ok] saved subtitle: ${copied.uri}\n"),
                        )
                    }
                    is SafCopyResult.NeedsRepick ->
                        job.copy(
                            subtitleOutcome = LegOutcome.FAILED.wireValue,
                            error = SafCopy.REPICK_REQUIRED,
                            statusLog = append(job.statusLog, "[error] ${copied.message}\n"),
                        )
                    is SafCopyResult.Failed ->
                        job.copy(
                            subtitleOutcome = LegOutcome.FAILED.wireValue,
                            error = copied.message,
                            statusLog = append(job.statusLog, "[error] ${copied.message}\n"),
                        )
                }
            persist(next)
            return next
        }

        private suspend fun recordHistory(
            job: DownloadJobEntity,
            copied: SafCopyResult.Saved,
            kind: String,
            detail: String,
        ) {
            try {
                history.record(
                    HistoryEntity(
                        uri = copied.uri,
                        kind = kind,
                        title = job.title,
                        videoId = job.videoId,
                        url = job.url,
                        detail = detail,
                        sizeBytes = copied.sizeBytes,
                        durationSec = job.durationSec,
                        whenEpoch = clock.nowMillis(),
                    ),
                )
            } catch (error: Exception) {
                // A broken history table must not turn a saved file into a failed leg.
            }
        }

        private fun onLine(
            job: DownloadJobEntity,
            line: String,
        ): DownloadJobEntity {
            var next = job.copy(statusLog = append(job.statusLog, line))
            val lowered = line.lowercase()
            if ("[audio]" in lowered) {
                next = next.copy(stage = DownloadJobEntity.STAGE_AUDIO)
            } else if ("merging formats into" in lowered ||
                lowered.trimStart().startsWith("[merger]")
            ) {
                next = next.copy(stage = DownloadJobEntity.STAGE_MERGING)
            }
            if (line.trimStart().startsWith("[warn]")) {
                val notice = line.trim().removePrefix("[warn]").trim()
                if (notice.isNotBlank()) next = next.copy(notice = notice)
            }
            return next
        }

        private suspend fun finish(
            job: DownloadJobEntity,
            staging: File,
        ) {
            val outcomes = listOf(job.videoOutcome, job.subtitleOutcome)
            val anyOk = LegOutcome.OK.wireValue in outcomes
            val anyCancelled = LegOutcome.CANCELLED.wireValue in outcomes
            val state =
                when {
                    anyOk -> DownloadJobEntity.STATE_DONE
                    anyCancelled -> DownloadJobEntity.STATE_CANCELLED
                    else -> DownloadJobEntity.STATE_FAILED
                }
            val final =
                job.copy(
                    state = state,
                    stage = DownloadJobEntity.STAGE_DONE,
                    progress = ProgressMapper.finalPercent(anyOk, job.progress),
                    statusLog = append(job.statusLog, jobMessage(job.copy(state = state))),
                )
            persist(final)
            if (anyOk) notifier.completion(final) else notifier.failure(final)
            staging.deleteRecursively()
        }

        private fun jobMessage(job: DownloadJobEntity): String {
            val saved =
                buildList {
                    if (job.videoOutcome == LegOutcome.OK.wireValue) add("video")
                    if (job.subtitleOutcome == LegOutcome.OK.wireValue) {
                        add("subtitle (${job.subtitleLang})")
                    }
                }
            var message =
                if (saved.isNotEmpty()) {
                    "Saved ${saved.joinToString(" and ")}."
                } else if (job.state == DownloadJobEntity.STATE_CANCELLED) {
                    "Download cancelled."
                } else {
                    "Download failed."
                }
            if (job.error.isNotBlank()) {
                val reason =
                    job.error.lineSequence().firstOrNull().orEmpty()
                        .split(Regex("\\s+")).filter { it.isNotBlank() }.joinToString(" ").take(200)
                if (reason.isNotBlank()) {
                    message += if (saved.isNotEmpty()) " — $reason" else " $reason"
                }
            }
            return message
        }

        private suspend fun foreground(job: DownloadJobEntity) {
            setForegroundAsync(notifier.foregroundInfo(job))
        }

        private suspend fun persist(job: DownloadJobEntity) {
            withContext(NonCancellable + io) {
                repository.update(job)
            }
        }

        private fun append(
            existing: String,
            line: String,
        ): String {
            val combined = existing + line
            return if (combined.length > MAX_LOG_CHARS) {
                combined.takeLast(MAX_LOG_CHARS)
            } else {
                combined
            }
        }

        companion object {
            private const val MAX_LOG_CHARS = 20_000
        }
    }
