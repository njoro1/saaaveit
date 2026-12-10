package io.saaaveit.app.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.domain.model.JobKind
import io.saaaveit.app.domain.model.LegOutcome
import io.saaaveit.app.domain.model.RetryMode
import javax.inject.Inject

/**
 * Work-side counterpart of workstream B's enqueue / cancel / retry use cases.
 *
 * Unique work name and KEEP policy are the serialisation invariant from plan
 * §7.1: no matter how many rows are inserted, only one lane runs.
 */
object QueueWork {
    const val UNIQUE_WORK_NAME = "download-queue"

    fun request(): OneTimeWorkRequest =
        OneTimeWorkRequestBuilder<DownloadQueueWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
}

interface DownloadQueueScheduler {
    /** Called after a queued or retry row has been inserted. */
    fun start()

    /** `WorkManager.cancelUniqueWork` -> worker `isStopped`. */
    fun cancel()
}

class WorkManagerQueueScheduler
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : DownloadQueueScheduler {
        override fun start() {
            WorkManager.getInstance(context)
                .enqueueUniqueWork(
                    QueueWork.UNIQUE_WORK_NAME,
                    ExistingWorkPolicy.KEEP,
                    QueueWork.request(),
                )
        }

        override fun cancel() {
            WorkManager.getInstance(context).cancelUniqueWork(QueueWork.UNIQUE_WORK_NAME)
        }
    }

/** No-WorkManager scheduler for direct construction in tests and fakes outside DI. */
object NoOpQueueScheduler : DownloadQueueScheduler {
    override fun start() = Unit

    override fun cancel() = Unit
}

/**
 * The one authoritative work-facing queue contract: enqueue, cancelActive and
 * retry. [DefaultQueueUseCases] owns the three [RetryMode] transformations and
 * the unique-work `download-queue` start/cancel calls; workstream B's use cases
 * delegate here instead of duplicating those cases.
 *
 * The explicit-mode overload exists so a caller can force a retry case (B's
 * `RetrySubtitleOnly` / `RetryVideoOnly` / `RetryFull`) without reimplementing it.
 */
interface QueueUseCases {
    suspend fun enqueue(job: DownloadJobEntity): Long

    fun cancelActive()

    suspend fun retry(job: DownloadJobEntity): Long?

    suspend fun retry(
        job: DownloadJobEntity,
        mode: RetryMode,
    ): Long?
}

class DefaultQueueUseCases
    @Inject
    constructor(
        private val repository: DownloadRepository,
        private val scheduler: DownloadQueueScheduler,
    ) : QueueUseCases {
        override suspend fun enqueue(job: DownloadJobEntity): Long {
            val id =
                repository.enqueue(
                    job.copy(id = 0L, state = DownloadJobEntity.STATE_QUEUED, error = ""),
                )
            scheduler.start()
            return id
        }

        override fun cancelActive() {
            scheduler.cancel()
        }

        /** Derives the case from the committed terminal row, then delegates. */
        override suspend fun retry(job: DownloadJobEntity): Long? {
            val mode = job.retryMode ?: return null
            return retry(job, mode)
        }

        /**
         * The single authoritative implementation of the three frozen retry cases
         * (Models.RetryMode). The duplicate guard is checked before inserting so a
         * queued retry cannot race its original; workstream B's RetryJob keeps its
         * richer result reporting but delegates the transformation and the lane
         * start here.
         */
        override suspend fun retry(
            job: DownloadJobEntity,
            mode: RetryMode,
        ): Long? {
            if (!job.retryable) return null
            if (repository.findActiveDuplicate(
                    job.videoId.ifEmpty { job.url },
                    job.formatSelector,
                    job.subtitleLang,
                ) != null
            ) {
                return null
            }

            val retry =
                when (mode) {
                    RetryMode.SUBTITLE_ONLY ->
                        job.copy(
                            kind = JobKind.SUBTITLE.wireValue,
                            formatSelector = "",
                            formatLabel = "",
                            expectJson = "",
                            videoOutcome = LegOutcome.SKIPPED.wireValue,
                            subtitleOutcome = LegOutcome.NONE.wireValue,
                        )
                    RetryMode.VIDEO_ONLY ->
                        job.copy(
                            kind = JobKind.VIDEO.wireValue,
                            subtitleLegWanted = false,
                            subtitleLang = "",
                            subtitleKind = "",
                            subtitleLabel = "",
                            videoOutcome = LegOutcome.NONE.wireValue,
                            subtitleOutcome = LegOutcome.SKIPPED.wireValue,
                        )
                    RetryMode.SAME_PICKS ->
                        job.copy(
                            videoOutcome =
                                if (job.kind == JobKind.SUBTITLE.wireValue) {
                                    LegOutcome.SKIPPED.wireValue
                                } else {
                                    LegOutcome.NONE.wireValue
                                },
                            subtitleOutcome =
                                if (job.subtitleLegWanted) {
                                    LegOutcome.NONE.wireValue
                                } else {
                                    LegOutcome.SKIPPED.wireValue
                                },
                        )
                }.copy(
                    id = 0L,
                    state = DownloadJobEntity.STATE_QUEUED,
                    stage = "",
                    progress = 0,
                    savedVideoUri = "",
                    savedSubtitleUri = "",
                    error = "",
                )

            val id = repository.enqueue(retry)
            scheduler.start()
            return id
        }
    }

/** Registered by the manifest so Cancel in the foreground notification works. */
class DownloadCancelReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != DownloadNotifier.ACTION_CANCEL) return
        WorkManager.getInstance(context).cancelUniqueWork(QueueWork.UNIQUE_WORK_NAME)
    }
}
