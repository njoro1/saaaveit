package io.saaaveit.app.domain.usecase

import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.repository.FakeDownloadRepository
import io.saaaveit.app.domain.model.JobKind
import io.saaaveit.app.domain.model.LegOutcome
import io.saaaveit.app.domain.model.RetryMode
import io.saaaveit.app.domain.model.SubtitleKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * All three frozen retry cases, authored during W1 and executed only in W4
 * (ANDROID_PLAN.md §9 / §11.3). No database, device or network is involved.
 */
class RetryJobTest {
    @Test
    fun `subtitle only retry keeps subtitle picks and clears video picks`() = runTest {
        val repo = FakeDownloadRepository(
            listOf(terminalJob(videoOutcome = LegOutcome.OK.wireValue)),
        )

        val result = RetryJob(repo)(JOB_ID)

        assertTrue(result is RetryResult.Enqueued)
        val enqueued = result as RetryResult.Enqueued
        assertEquals(RetryMode.SUBTITLE_ONLY, enqueued.mode)

        val retry = repo.snapshot().first { it.id == enqueued.id }
        assertEquals(JobKind.SUBTITLE.wireValue, retry.kind)
        assertEquals("", retry.formatSelector)
        assertEquals("", retry.formatLabel)
        assertEquals("", retry.expectJson)
        assertEquals("ja", retry.subtitleLang)
        assertEquals(SubtitleKind.AUTO.wireValue, retry.subtitleKind)
        assertEquals("Japanese · auto", retry.subtitleLabel)
        assertTrue(retry.subtitleLegWanted)
        assertEquals("", retry.savedVideoUri)
        assertEquals("", retry.savedSubtitleUri)
        assertEquals(DownloadJobEntity.STATE_QUEUED, retry.state)
        assertEquals(LegOutcome.SKIPPED.wireValue, retry.videoOutcome)
        assertEquals(LegOutcome.NONE.wireValue, retry.subtitleOutcome)
        assertEquals(0, retry.progress)

        // The terminal row is a record: its committed picks must not be mutated.
        val original = repo.snapshot().first { it.id == JOB_ID }
        assertEquals(JobKind.VIDEO.wireValue, original.kind)
        assertEquals(FORMAT_KEY, original.formatSelector)
        assertEquals(LegOutcome.OK.wireValue, original.videoOutcome)
    }

    @Test
    fun `video only retry keeps committed video picks and drops the saved subtitle`() = runTest {
        val repo = FakeDownloadRepository(
            listOf(terminalJob(subtitleOutcome = LegOutcome.OK.wireValue)),
        )

        val result = RetryJob(repo)(JOB_ID)

        assertTrue(result is RetryResult.Enqueued)
        val enqueued = result as RetryResult.Enqueued
        assertEquals(RetryMode.VIDEO_ONLY, enqueued.mode)

        val retry = repo.snapshot().first { it.id == enqueued.id }
        assertEquals(JobKind.VIDEO.wireValue, retry.kind)
        assertEquals(FORMAT_KEY, retry.formatSelector)
        assertEquals("VP9 720p", retry.formatLabel)
        assertEquals(EXPECT_JSON, retry.expectJson)
        assertEquals("", retry.subtitleLang)
        assertEquals("", retry.subtitleKind)
        assertEquals("", retry.subtitleLabel)
        assertEquals(false, retry.subtitleLegWanted)
        assertEquals("", retry.savedVideoUri)
        assertEquals("", retry.savedSubtitleUri)

        val original = repo.snapshot().first { it.id == JOB_ID }
        assertEquals(LegOutcome.OK.wireValue, original.subtitleOutcome)
        assertEquals("content://saved-subtitle", original.savedSubtitleUri)
    }

    @Test
    fun `full retry reuses every committed pick when neither leg saved`() = runTest {
        val repo = FakeDownloadRepository(listOf(terminalJob()))

        val result = RetryJob(repo)(JOB_ID)

        assertTrue(result is RetryResult.Enqueued)
        val enqueued = result as RetryResult.Enqueued
        // "FULL" in the workstream brief is SAME_PICKS in the frozen enum.
        assertEquals(RetryMode.SAME_PICKS, enqueued.mode)

        val retry = repo.snapshot().first { it.id == enqueued.id }
        assertEquals(JobKind.VIDEO.wireValue, retry.kind)
        assertEquals(FORMAT_KEY, retry.formatSelector)
        assertEquals("VP9 720p", retry.formatLabel)
        assertEquals(EXPECT_JSON, retry.expectJson)
        assertEquals("ja", retry.subtitleLang)
        assertEquals(SubtitleKind.AUTO.wireValue, retry.subtitleKind)
        assertTrue(retry.subtitleLegWanted)
        assertEquals(DownloadJobEntity.STATE_QUEUED, retry.state)
        assertEquals("", retry.error)
        assertTrue(retry.createdAt > 0L)
    }

    @Test
    fun `cancelled partial job still retries only the missing subtitle leg`() = runTest {
        val repo = FakeDownloadRepository(
            listOf(
                terminalJob(
                    state = DownloadJobEntity.STATE_CANCELLED,
                    videoOutcome = LegOutcome.OK.wireValue,
                    subtitleOutcome = LegOutcome.CANCELLED.wireValue,
                ),
            ),
        )

        val result = RetryJob(repo)(JOB_ID)

        assertTrue(result is RetryResult.Enqueued)
        assertEquals(RetryMode.SUBTITLE_ONLY, (result as RetryResult.Enqueued).mode)
    }

    @Test
    fun `duplicate guard refuses a retry matching an active job`() = runTest {
        val terminal = terminalJob(videoOutcome = LegOutcome.OK.wireValue)
        val active = terminal.copy(
            id = 7L,
            state = DownloadJobEntity.STATE_QUEUED,
            createdAt = 200L,
        )
        val repo = FakeDownloadRepository(listOf(terminal, active))

        val result = RetryJob(repo)(JOB_ID)

        assertTrue(result is RetryResult.Duplicate)
        val duplicate = result as RetryResult.Duplicate
        assertEquals(7L, duplicate.id)
        assertEquals(RetryMode.SUBTITLE_ONLY, duplicate.mode)
        assertEquals(2, repo.snapshot().size)
    }

    @Test
    fun `fully saved job is not retryable`() = runTest {
        val repo = FakeDownloadRepository(
            listOf(
                terminalJob(
                    state = DownloadJobEntity.STATE_DONE,
                    videoOutcome = LegOutcome.OK.wireValue,
                    subtitleOutcome = LegOutcome.OK.wireValue,
                ),
            ),
        )

        val result = RetryJob(repo)(JOB_ID)

        assertTrue(result is RetryResult.NotRetryable)
        assertEquals(1, repo.snapshot().size)
    }

    @Test
    fun `explicit mode entry points force each of the three cases`() = runTest {
        val failed = FakeDownloadRepository(listOf(terminalJob()))
        val full = RetryFull(RetryJob(failed))(JOB_ID)
        assertTrue(full is RetryResult.Enqueued)
        assertEquals(RetryMode.SAME_PICKS, (full as RetryResult.Enqueued).mode)

        val partial = FakeDownloadRepository(
            listOf(terminalJob(videoOutcome = LegOutcome.OK.wireValue)),
        )
        val videoOnly = RetryVideoOnly(RetryJob(partial))(JOB_ID)
        assertTrue(videoOnly is RetryResult.Enqueued)
        assertEquals(RetryMode.VIDEO_ONLY, (videoOnly as RetryResult.Enqueued).mode)

        val subtitleOnly = RetrySubtitleOnly(RetryJob(partial))(JOB_ID)
        assertTrue(subtitleOnly is RetryResult.Enqueued)
        assertEquals(RetryMode.SUBTITLE_ONLY, (subtitleOnly as RetryResult.Enqueued).mode)
    }

    @Test
    fun `missing job is reported without inserting`() = runTest {
        val result = RetryJob(FakeDownloadRepository())(999L)
        assertTrue(result is RetryResult.Missing)
    }

    private fun terminalJob(
        state: String = DownloadJobEntity.STATE_FAILED,
        videoOutcome: String = LegOutcome.FAILED.wireValue,
        subtitleOutcome: String = LegOutcome.FAILED.wireValue,
        kind: String = JobKind.VIDEO.wireValue,
    ): DownloadJobEntity = DownloadJobEntity(
        id = JOB_ID,
        url = "https://example.invalid/watch?v=abc",
        videoId = "abc",
        title = "A title",
        kind = kind,
        codec = "vp9",
        resolution = "720",
        formatSelector = FORMAT_KEY,
        formatLabel = "VP9 720p",
        expectJson = EXPECT_JSON,
        outBaseName = "A title [abc]",
        saveTreeUri = "content://tree",
        subtitleLang = "ja",
        subtitleKind = SubtitleKind.AUTO.wireValue,
        subtitleLabel = "Japanese · auto",
        subtitleLegWanted = true,
        state = state,
        stage = DownloadJobEntity.STAGE_DONE,
        progress = 100,
        videoOutcome = videoOutcome,
        subtitleOutcome = subtitleOutcome,
        savedVideoUri = "content://saved-video",
        savedSubtitleUri = "content://saved-subtitle",
        error = "network: disconnected",
        notice = "[warn] height mismatch",
        statusLog = "line",
        createdAt = 100L,
    )

    private companion object {
        const val JOB_ID = 41L
        const val FORMAT_KEY = "v:401+a:140"
        const val EXPECT_JSON = "{\"expected\":true}"
    }
}
