package io.saaaveit.app.work

import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.domain.model.JobKind
import io.saaaveit.app.domain.model.LegOutcome
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The three frozen retry cases (Models.RetryMode) and the work-side enqueue /
 * cancel wiring. Authored for W4; not executed during the build waves.
 */
class QueueUseCasesTest {
    private fun useCases(repository: FakeDownloadRepository, scheduler: FakeScheduler) =
        DefaultQueueUseCases(repository, scheduler)

    @Test
    fun enqueue_inserts_a_fresh_queued_row_and_starts_the_lane() = runTest {
        val repository = FakeDownloadRepository()
        val scheduler = FakeScheduler()
        val id = useCases(repository, scheduler).enqueue(testJob(id = 42, state = DownloadJobEntity.STATE_FAILED))

        assertEquals(1L, id)
        assertEquals(DownloadJobEntity.STATE_QUEUED, repository.current(id).state)
        assertEquals(1, scheduler.starts)
    }

    @Test
    fun cancel_uses_cancel_unique_work() = runTest {
        val scheduler = FakeScheduler()
        useCases(FakeDownloadRepository(), scheduler).cancelActive()
        assertEquals(1, scheduler.cancels)
    }

    @Test
    fun retry_case_one_video_ok_subtitle_failed_is_subtitle_only() = runTest {
        val repository = FakeDownloadRepository().also {
            it.seed(
                testJob(
                    1,
                    state = DownloadJobEntity.STATE_DONE,
                    videoOutcome = LegOutcome.OK.wireValue,
                    subtitleOutcome = LegOutcome.FAILED.wireValue,
                    savedVideoUri = "content://documents/video",
                ),
            )
        }
        val scheduler = FakeScheduler()

        val id = useCases(repository, scheduler).retry(repository.current(1))

        assertNotNull(id)
        val retry = repository.current(id!!)
        assertEquals(JobKind.SUBTITLE.wireValue, retry.kind)
        assertEquals("", retry.formatSelector)
        assertEquals("", retry.expectJson)
        assertEquals("ja", retry.subtitleLang)
        assertEquals("auto", retry.subtitleKind)
        assertEquals(LegOutcome.SKIPPED.wireValue, retry.videoOutcome)
        assertEquals(LegOutcome.NONE.wireValue, retry.subtitleOutcome)
        assertEquals(DownloadJobEntity.STATE_QUEUED, retry.state)
        assertTrue(retry.subtitleLegWanted)
        assertEquals(1, scheduler.starts)
    }

    @Test
    fun retry_case_two_subtitle_ok_video_failed_is_video_only() = runTest {
        val repository = FakeDownloadRepository().also {
            it.seed(
                testJob(
                    2,
                    state = DownloadJobEntity.STATE_DONE,
                    videoOutcome = LegOutcome.FAILED.wireValue,
                    subtitleOutcome = LegOutcome.OK.wireValue,
                ),
            )
        }
        val scheduler = FakeScheduler()

        val id = useCases(repository, scheduler).retry(repository.current(2))

        assertNotNull(id)
        val retry = repository.current(id!!)
        assertEquals(JobKind.VIDEO.wireValue, retry.kind)
        assertEquals("v:401+a:140", retry.formatSelector)
        assertEquals(false, retry.subtitleLegWanted)
        assertEquals("", retry.subtitleLang)
        assertEquals("", retry.subtitleKind)
        assertEquals(LegOutcome.NONE.wireValue, retry.videoOutcome)
        assertEquals(LegOutcome.SKIPPED.wireValue, retry.subtitleOutcome)
    }

    @Test
    fun retry_case_three_fully_failed_keeps_the_same_picks() = runTest {
        val repository = FakeDownloadRepository().also {
            it.seed(
                testJob(
                    3,
                    state = DownloadJobEntity.STATE_FAILED,
                    videoOutcome = LegOutcome.FAILED.wireValue,
                    subtitleOutcome = LegOutcome.FAILED.wireValue,
                ),
            )
        }

        val id = useCases(repository, FakeScheduler()).retry(repository.current(3))

        assertNotNull(id)
        val retry = repository.current(id!!)
        assertEquals(JobKind.VIDEO.wireValue, retry.kind)
        assertEquals("v:401+a:140", retry.formatSelector)
        assertEquals("ja", retry.subtitleLang)
        assertEquals("auto", retry.subtitleKind)
        assertTrue(retry.subtitleLegWanted)
        assertEquals(LegOutcome.NONE.wireValue, retry.videoOutcome)
        assertEquals(LegOutcome.NONE.wireValue, retry.subtitleOutcome)
    }

    @Test
    fun a_duplicate_pending_job_blocks_the_retry() = runTest {
        val original = testJob(
            4,
            state = DownloadJobEntity.STATE_FAILED,
            videoOutcome = LegOutcome.FAILED.wireValue,
            subtitleOutcome = LegOutcome.FAILED.wireValue,
        )
        val repository = FakeDownloadRepository().also {
            it.seed(original)
            it.seed(
                testJob(
                    5,
                    state = DownloadJobEntity.STATE_QUEUED,
                    url = original.url,
                    videoId = original.videoId,
                ),
            )
        }
        val scheduler = FakeScheduler()

        assertNull(useCases(repository, scheduler).retry(repository.current(4)))
        assertEquals(2, repository.state.value.size)
        assertEquals(0, scheduler.starts)
    }

    @Test
    fun a_fully_saved_job_is_not_retryable() = runTest {
        val repository = FakeDownloadRepository().also {
            it.seed(
                testJob(
                    6,
                    state = DownloadJobEntity.STATE_DONE,
                    videoOutcome = LegOutcome.OK.wireValue,
                    subtitleOutcome = LegOutcome.OK.wireValue,
                ),
            )
        }
        assertNull(useCases(repository, FakeScheduler()).retry(repository.current(6)))
    }
}
