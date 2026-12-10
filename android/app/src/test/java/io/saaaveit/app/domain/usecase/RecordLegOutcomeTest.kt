package io.saaaveit.app.domain.usecase

import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.repository.FakeDownloadRepository
import io.saaaveit.app.domain.model.FailureCode
import io.saaaveit.app.domain.model.JobKind
import io.saaaveit.app.domain.model.LegOutcome
import io.saaaveit.app.domain.model.LegResult
import io.saaaveit.app.domain.model.RetryMode
import io.saaaveit.app.domain.model.SubtitleKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Independent-leg behaviour asserted at the data layer, before W4 wiring. */
class RecordLegOutcomeTest {
    @Test
    fun `a failed subtitle leg never suppresses an already saved video`() = runTest {
        val repo = FakeDownloadRepository(listOf(queuedJob()))
        val record = RecordLegOutcome(repo)

        val afterVideo = record(
            LegUpdate(
                jobId = JOB_ID,
                leg = DownloadLeg.VIDEO,
                result = LegResult.Ok("/staging/41/video.mp4"),
                savedUri = "content://saved-video",
                stage = DownloadJobEntity.STAGE_SUBTITLE,
                progress = 85,
            ),
        )
        assertTrue(afterVideo is RecordResult.Recorded)
        val videoOnly = (afterVideo as RecordResult.Recorded).job
        assertEquals(DownloadJobEntity.STATE_RUNNING, videoOnly.state)
        assertEquals(LegOutcome.OK.wireValue, videoOnly.videoOutcome)
        assertEquals(LegOutcome.NONE.wireValue, videoOnly.subtitleOutcome)
        assertEquals("content://saved-video", videoOnly.savedVideoUri)

        val afterSubtitle = record(
            LegUpdate(
                jobId = JOB_ID,
                leg = DownloadLeg.SUBTITLE,
                result = LegResult.Error(FailureCode.throttled, "HTTP 429"),
            ),
        )
        val partial = (afterSubtitle as RecordResult.Recorded).job
        assertEquals(DownloadJobEntity.STATE_DONE, partial.state)
        assertEquals(LegOutcome.OK.wireValue, partial.videoOutcome)
        assertEquals(LegOutcome.FAILED.wireValue, partial.subtitleOutcome)
        assertEquals("content://saved-video", partial.savedVideoUri)
        assertEquals("", partial.savedSubtitleUri)
        assertTrue(partial.partial)
        assertTrue(partial.retryable)
        assertEquals(RetryMode.SUBTITLE_ONLY, partial.retryMode)
        assertTrue(partial.error.contains("throttled"))

        // No leg may rewrite the committed picks.
        assertEquals("v:401+a:140", partial.formatSelector)
        assertEquals("ja", partial.subtitleLang)
        assertEquals(SubtitleKind.AUTO.wireValue, partial.subtitleKind)
    }

    @Test
    fun `a failed video leg still lets the subtitle leg succeed`() = runTest {
        val repo = FakeDownloadRepository(listOf(queuedJob()))
        val record = RecordLegOutcome(repo)

        record(
            LegUpdate(
                jobId = JOB_ID,
                leg = DownloadLeg.VIDEO,
                result = LegResult.Error(FailureCode.network, "disconnected"),
            ),
        )
        val afterSubtitle = record(
            LegUpdate(
                jobId = JOB_ID,
                leg = DownloadLeg.SUBTITLE,
                result = LegResult.Ok("/staging/41/subtitle.srt"),
                savedUri = "content://saved-subtitle",
            ),
        )
        val partial = (afterSubtitle as RecordResult.Recorded).job
        assertEquals(LegOutcome.FAILED.wireValue, partial.videoOutcome)
        assertEquals(LegOutcome.OK.wireValue, partial.subtitleOutcome)
        assertTrue(partial.partial)
        assertEquals(RetryMode.VIDEO_ONLY, partial.retryMode)
    }

    @Test
    fun `skipped legs make a subtitle only job terminal after one outcome`() = runTest {
        val repo = FakeDownloadRepository(
            listOf(queuedJob().copy(kind = JobKind.SUBTITLE.wireValue)),
        )
        val result = RecordLegOutcome(repo)(
            LegUpdate(
                jobId = JOB_ID,
                leg = DownloadLeg.SUBTITLE,
                result = LegResult.Ok("/staging/41/subtitle.srt"),
                savedUri = "content://saved-subtitle",
            ),
        )
        val done = (result as RecordResult.Recorded).job
        assertEquals(DownloadJobEntity.STATE_DONE, done.state)
        assertEquals(LegOutcome.NONE.wireValue, done.videoOutcome)
        assertEquals(LegOutcome.OK.wireValue, done.subtitleOutcome)
        assertEquals(false, done.retryable)
    }

    private fun queuedJob(): DownloadJobEntity = DownloadJobEntity(
        id = JOB_ID,
        url = "https://example.invalid/watch?v=abc",
        videoId = "abc",
        title = "A title",
        kind = JobKind.VIDEO.wireValue,
        formatSelector = "v:401+a:140",
        formatLabel = "VP9 720p",
        outBaseName = "A title [abc]",
        saveTreeUri = "content://tree",
        subtitleLang = "ja",
        subtitleKind = SubtitleKind.AUTO.wireValue,
        subtitleLabel = "Japanese · auto",
        subtitleLegWanted = true,
        state = DownloadJobEntity.STATE_QUEUED,
        createdAt = 10L,
    )

    private companion object {
        const val JOB_ID = 41L
    }
}
