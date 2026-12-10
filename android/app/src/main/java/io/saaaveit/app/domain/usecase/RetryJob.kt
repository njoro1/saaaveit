package io.saaaveit.app.domain.usecase

import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.domain.model.RetryMode
import io.saaaveit.app.work.DefaultQueueUseCases
import io.saaaveit.app.work.NoOpQueueScheduler
import io.saaaveit.app.work.QueueUseCases
import javax.inject.Inject

sealed interface RetryResult {
    data class Enqueued(val id: Long, val mode: RetryMode) : RetryResult

    data class Duplicate(val id: Long, val mode: RetryMode) : RetryResult

    data class NotRetryable(val jobId: Long) : RetryResult

    data class Missing(val jobId: Long) : RetryResult
}

/**
 * Retry from the committed terminal row, never from the live form.
 *
 * The three [RetryMode] transformations and the queue start live in D's
 * [QueueUseCases]; this use case keeps the richer `RetryResult` reporting and
 * its dual-identity duplicate guard (a subtitle-only retry must not race an
 * active full job with the same output basename).
 */
class RetryJob
    @Inject
    constructor(
        private val repository: DownloadRepository,
        private val queue: QueueUseCases = DefaultQueueUseCases(repository, NoOpQueueScheduler),
    ) {
        suspend operator fun invoke(jobId: Long): RetryResult {
            val job = repository.getJob(jobId) ?: return RetryResult.Missing(jobId)
            val mode = job.retryMode ?: return RetryResult.NotRetryable(jobId)
            return apply(job, mode)
        }

        suspend operator fun invoke(
            jobId: Long,
            mode: RetryMode,
        ): RetryResult {
            val job = repository.getJob(jobId) ?: return RetryResult.Missing(jobId)
            if (!job.retryable) return RetryResult.NotRetryable(jobId)
            return apply(job, mode)
        }

        suspend fun apply(
            job: DownloadJobEntity,
            mode: RetryMode,
        ): RetryResult {
            if (!job.retryable) return RetryResult.NotRetryable(job.id)

            // Identity of the row the authoritative QueueUseCases will insert:
            // SUBTITLE_ONLY clears the stream key, VIDEO_ONLY clears the track.
            val transformedSelector = if (mode == RetryMode.SUBTITLE_ONLY) "" else job.formatSelector
            val transformedLang = if (mode == RetryMode.VIDEO_ONLY) "" else job.subtitleLang
            val videoIdOrUrl = job.videoId.ifEmpty { job.url }
            val keys =
                linkedSetOf(
                    RetryKey(videoIdOrUrl, transformedSelector, transformedLang),
                    RetryKey(videoIdOrUrl, job.formatSelector, job.subtitleLang),
                )
            for (key in keys) {
                val active =
                    repository.findActiveDuplicate(
                        key.videoIdOrUrl,
                        key.formatSelector,
                        key.subtitleLang,
                    )
                if (active != null && active.id != job.id) {
                    return RetryResult.Duplicate(active.id, mode)
                }
            }
            val id = queue.retry(job, mode) ?: return RetryResult.NotRetryable(job.id)
            return RetryResult.Enqueued(id, mode)
        }

        private data class RetryKey(
            val videoIdOrUrl: String,
            val formatSelector: String,
            val subtitleLang: String,
        )
    }
