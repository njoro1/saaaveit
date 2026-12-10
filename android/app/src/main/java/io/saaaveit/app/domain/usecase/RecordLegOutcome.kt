package io.saaaveit.app.domain.usecase

import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.domain.model.JobKind
import io.saaaveit.app.domain.model.LegOutcome
import io.saaaveit.app.domain.model.LegResult
import javax.inject.Inject

/** The two independent legs of a committed job. */
enum class DownloadLeg { VIDEO, SUBTITLE }

data class LegUpdate(
    val jobId: Long,
    val leg: DownloadLeg,
    val result: LegResult,
    /** Final SAF URI after the pipeline copies the staged file; "" if none. */
    val savedUri: String = "",
    val stage: String? = null,
    val progress: Int? = null,
    val notice: String? = null,
    val statusLine: String? = null,
)

sealed interface RecordResult {
    data class Recorded(val job: DownloadJobEntity) : RecordResult

    data class Missing(val jobId: Long) : RecordResult
}

/**
 * Records one leg without touching the other leg or any committed pick.
 *
 * This is the data-layer guarantee behind "a failed leg must never suppress the
 * other leg" (plan §1). `state` is derived only from outcomes: a partial success
 * is `done` with `retryable == true`, so the frozen entity derivation decides
 * which leg a retry re-runs. A leg still in flight keeps the job `running`.
 */
class RecordLegOutcome
    @Inject
    constructor(
        private val repository: DownloadRepository,
    ) {
        suspend operator fun invoke(update: LegUpdate): RecordResult {
            val job = repository.getJob(update.jobId) ?: return RecordResult.Missing(update.jobId)
            val outcome =
                when (update.result) {
                    is LegResult.Ok -> LegOutcome.OK.wireValue
                    LegResult.Cancelled -> LegOutcome.CANCELLED.wireValue
                    is LegResult.Error -> LegOutcome.FAILED.wireValue
                }
            val errorText =
                when (val result = update.result) {
                    is LegResult.Error -> "${result.code.name}: ${result.message}"
                    else -> ""
                }

            val published =
                job.copy(
                    videoOutcome = if (update.leg == DownloadLeg.VIDEO) outcome else job.videoOutcome,
                    subtitleOutcome = if (update.leg == DownloadLeg.SUBTITLE) outcome else job.subtitleOutcome,
                    savedVideoUri = publishedUri(update, job.savedVideoUri, DownloadLeg.VIDEO),
                    savedSubtitleUri = publishedUri(update, job.savedSubtitleUri, DownloadLeg.SUBTITLE),
                    stage = update.stage ?: job.stage,
                    progress = update.progress ?: job.progress,
                    error = errorText,
                    notice = update.notice ?: job.notice,
                    statusLog = appendStatus(job.statusLog, update.statusLine),
                )

            val wantsSubtitle = job.subtitleLegWanted || job.kind == JobKind.SUBTITLE.wireValue
            val videoEffective =
                if (job.kind == JobKind.SUBTITLE.wireValue) {
                    LegOutcome.SKIPPED.wireValue
                } else {
                    published.videoOutcome
                }
            val subtitleEffective =
                if (!wantsSubtitle) {
                    LegOutcome.SKIPPED.wireValue
                } else {
                    published.subtitleOutcome
                }
            val effective = listOf(videoEffective, subtitleEffective)
            val anyOk = LegOutcome.OK.wireValue in effective
            val allTerminal = effective.none { it == LegOutcome.NONE.wireValue }
            val state =
                when {
                    !allTerminal -> DownloadJobEntity.STATE_RUNNING
                    anyOk -> DownloadJobEntity.STATE_DONE
                    effective.all { it == LegOutcome.CANCELLED.wireValue || it == LegOutcome.SKIPPED.wireValue } ->
                        DownloadJobEntity.STATE_CANCELLED
                    else -> DownloadJobEntity.STATE_FAILED
                }

            val finished = published.copy(state = state)
            repository.update(finished)
            return RecordResult.Recorded(finished)
        }

        private fun publishedUri(
            update: LegUpdate,
            current: String,
            leg: DownloadLeg,
        ): String {
            if (update.leg != leg || update.result !is LegResult.Ok) return current
            return update.savedUri.ifBlank { current }
        }

        private fun appendStatus(
            existing: String,
            line: String?,
        ): String =
            when {
                line.isNullOrBlank() -> existing
                existing.isEmpty() -> line
                else -> "$existing\n$line"
            }
    }
