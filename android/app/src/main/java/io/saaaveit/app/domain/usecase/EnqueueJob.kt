package io.saaaveit.app.domain.usecase

import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.domain.model.LegOutcome
import io.saaaveit.app.work.DefaultQueueUseCases
import io.saaaveit.app.work.NoOpQueueScheduler
import io.saaaveit.app.work.QueueUseCases
import javax.inject.Inject

/** Outcome of [EnqueueJob], so callers can show "already in queue" without throwing. */
sealed interface EnqueueResult {
    data class Inserted(val id: Long) : EnqueueResult

    data class Duplicate(val existingId: Long) : EnqueueResult
}

/**
 * Commits a snapshot of the form's picks into the queue.
 *
 * A new row always gets a fresh id and a fresh queued state, so no mutation of
 * a terminal row can ever change what a retry replays. The duplicate check uses
 * the desktop identity `(video id or url, format selector, subtitle language)`
 * over pending/running rows only.
 *
 * Insertion and lane start are delegated to D's [QueueUseCases], which owns the
 * unique `download-queue` work; the duplicate policy stays here because it is
 * part of this use case's result contract.
 */
class EnqueueJob
    @Inject
    constructor(
        private val repository: DownloadRepository,
        private val queue: QueueUseCases = DefaultQueueUseCases(repository, NoOpQueueScheduler),
    ) {
        suspend operator fun invoke(
            job: DownloadJobEntity,
            guardDuplicates: Boolean = true,
        ): EnqueueResult {
            val prepared = prepare(job, System.currentTimeMillis())
            if (guardDuplicates) {
                val duplicate =
                    repository.findActiveDuplicate(
                        prepared.videoId.ifEmpty { prepared.url },
                        prepared.formatSelector,
                        prepared.subtitleLang,
                    )
                if (duplicate != null) return EnqueueResult.Duplicate(duplicate.id)
            }
            return EnqueueResult.Inserted(queue.enqueue(prepared))
        }

        /** Pure preparation helper, exposed for deterministic unit tests. */
        fun prepare(
            job: DownloadJobEntity,
            now: Long,
        ): DownloadJobEntity =
            job.copy(
                id = 0L,
                createdAt = if (job.createdAt == 0L) now else job.createdAt,
                state = DownloadJobEntity.STATE_QUEUED,
                stage = "",
                progress = 0,
                videoOutcome = LegOutcome.NONE.wireValue,
                subtitleOutcome = LegOutcome.NONE.wireValue,
                savedVideoUri = "",
                savedSubtitleUri = "",
                error = "",
                notice = "",
                statusLog = "",
            )
    }
