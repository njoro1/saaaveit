package io.saaaveit.app.domain.usecase

import io.saaaveit.app.domain.model.RetryMode
import javax.inject.Inject

/**
 * Explicit entry points for the three frozen retry cases. They exist so a
 * screen (or a test) can force a case rather than relying only on the derived
 * `DownloadJobEntity.retryMode`. All three share the duplicate guard in
 * [RetryJob].
 *
 * "FULL" in the workstream brief corresponds to [RetryMode.SAME_PICKS] in the
 * frozen enum: re-run the same committed picks because neither leg saved a file.
 */

class RetrySubtitleOnly
    @Inject
    constructor(
        private val retryJob: RetryJob,
    ) {
        suspend operator fun invoke(jobId: Long): RetryResult = retryJob(jobId, RetryMode.SUBTITLE_ONLY)
    }

class RetryVideoOnly
    @Inject
    constructor(
        private val retryJob: RetryJob,
    ) {
        suspend operator fun invoke(jobId: Long): RetryResult = retryJob(jobId, RetryMode.VIDEO_ONLY)
    }

class RetryFull
    @Inject
    constructor(
        private val retryJob: RetryJob,
    ) {
        suspend operator fun invoke(jobId: Long): RetryResult = retryJob(jobId, RetryMode.SAME_PICKS)
    }
