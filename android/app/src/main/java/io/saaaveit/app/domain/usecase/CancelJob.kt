package io.saaaveit.app.domain.usecase

import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.domain.model.JobKind
import io.saaaveit.app.domain.model.LegOutcome
import io.saaaveit.app.work.DefaultQueueUseCases
import io.saaaveit.app.work.NoOpQueueScheduler
import io.saaaveit.app.work.QueueUseCases
import javax.inject.Inject

sealed interface CancelResult {
    data class Cancelled(val id: Long) : CancelResult

    data class NotActive(val id: Long) : CancelResult

    data class Missing(val id: Long) : CancelResult
}

/**
 * Marks an active job cancelled and leaves it as a retryable terminal row.
 *
 * The unique work is cancelled through D's [QueueUseCases] (which calls
 * `WorkManager.cancelUniqueWork("download-queue")`); the worker polls
 * `isStopped` in each leg. This use case makes the cancel visible in Room
 * immediately, even if the worker has not observed the cancellation yet. Only
 * outcomes that have not happened yet are flipped to `cancelled` — a leg that
 * already saved a file keeps its `ok` so a partial success stays retryable with
 * just the missing leg.
 */
class CancelJob
    @Inject
    constructor(
        private val repository: DownloadRepository,
        private val queue: QueueUseCases = DefaultQueueUseCases(repository, NoOpQueueScheduler),
    ) {
        suspend operator fun invoke(jobId: Long): CancelResult {
            val job = repository.getJob(jobId) ?: return CancelResult.Missing(jobId)
            if (job.state !in DownloadJobEntity.ACTIVE_STATES) {
                return CancelResult.NotActive(jobId)
            }
            // Stop the unique `download-queue` work first, then make cancellation
            // visible in Room so a terminal row is available for retry immediately.
            queue.cancelActive()
            repository.update(
                job.copy(
                    state = DownloadJobEntity.STATE_CANCELLED,
                    stage = DownloadJobEntity.STAGE_DONE,
                    videoOutcome = preserveOrCancel(job.videoOutcome),
                    subtitleOutcome =
                        if (job.subtitleLegWanted || job.kind == JobKind.SUBTITLE.wireValue) {
                            preserveOrCancel(job.subtitleOutcome)
                        } else {
                            job.subtitleOutcome
                        },
                    error = "",
                ),
            )
            return CancelResult.Cancelled(jobId)
        }

        private fun preserveOrCancel(outcome: String): String =
            if (outcome == LegOutcome.NONE.wireValue) LegOutcome.CANCELLED.wireValue else outcome
    }
