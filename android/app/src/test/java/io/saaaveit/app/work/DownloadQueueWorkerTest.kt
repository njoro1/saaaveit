package io.saaaveit.app.work

import androidx.work.ListenableWorker
import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.domain.model.FailureCode
import io.saaaveit.app.domain.model.LegOutcome
import io.saaaveit.app.domain.model.LegResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/**
 * Authored for W4; never run during the build waves (ANDROID_PROGRESS.md).
 * Every engine call is a fake — no device, no emulator, no live URL.
 */
class DownloadQueueWorkerTest {
    @Test
    fun one_serialised_lane_runs_jobs_in_order_and_persists_every_leg() = runTest {
        val filesDir = Files.createTempDirectory("saaaveit-queue").toFile()
        val repository = FakeDownloadRepository()
        repository.seed(testJob(1))
        repository.seed(testJob(2))
        val engine = FakeMediaEngine()
        val saf = FakeSafOperations()
        val notifier = FakeNotifier()
        val history = FakeHistoryRepository()
        val deps = testDeps(repository, filesDir, engine, saf, history = history, notifier = notifier)

        val result = buildWorker(workerContext(filesDir), deps).doWork()

        assertTrue(result is ListenableWorker.Result.Success)
        assertEquals(
            listOf("https://video.example/watch?v=1", "https://video.example/watch?v=2"),
            engine.videoRequests.map { it.url },
        )
        assertEquals(engine.videoRequests.map { it.url }, engine.subtitleRequests.map { it.url })
        assertEquals(4, saf.created.size)
        assertEquals(2, notifier.completions.size)
        assertEquals(DownloadJobEntity.STATE_DONE, repository.current(1).state)
        assertEquals(DownloadJobEntity.STATE_DONE, repository.current(2).state)
        assertEquals(2, history.records.count { it.kind == "video" })
        assertEquals(2, history.records.count { it.kind == "subtitle" })
        assertTrue(repository.updates.any { it.id == 1L && it.stage == DownloadJobEntity.STAGE_VIDEO })
        assertTrue(repository.updates.any { it.id == 1L && it.stage == DownloadJobEntity.STAGE_SUBTITLE })
        assertTrue(repository.updates.any { it.id == 1L && it.videoOutcome == LegOutcome.OK.wireValue })
        assertTrue(repository.updates.any { it.id == 1L && it.subtitleOutcome == LegOutcome.OK.wireValue })
    }

    @Test
    fun a_failed_video_leg_does_not_suppress_the_subtitle_leg() = runTest {
        val filesDir = Files.createTempDirectory("saaaveit-queue").toFile()
        val repository = FakeDownloadRepository().also { it.seed(testJob(3)) }
        val engine = FakeMediaEngine().also {
            it.videoResult = { _, _, _ -> LegResult.Error(FailureCode.throttled, "HTTP 429 from the host") }
        }
        val history = FakeHistoryRepository()
        val deps = testDeps(repository, filesDir, engine, history = history)

        buildWorker(workerContext(filesDir), deps).doWork()

        assertEquals(1, engine.subtitleRequests.size)
        val job = repository.current(3)
        assertEquals(LegOutcome.FAILED.wireValue, job.videoOutcome)
        assertEquals(LegOutcome.OK.wireValue, job.subtitleOutcome)
        assertEquals(DownloadJobEntity.STATE_DONE, job.state)
        assertTrue(job.partial)
        assertEquals(1, history.records.size)
        assertEquals("subtitle", history.records.single().kind)
    }

    @Test
    fun a_cancelled_leg_marks_cancelled_and_skips_the_pending_subtitle() = runTest {
        val filesDir = Files.createTempDirectory("saaaveit-queue").toFile()
        val repository = FakeDownloadRepository().also { it.seed(testJob(4)) }
        val engine = FakeMediaEngine().also {
            it.videoResult = { _, _, _ -> LegResult.Cancelled }
        }
        val notifier = FakeNotifier()
        val deps = testDeps(repository, filesDir, engine, notifier = notifier)

        buildWorker(workerContext(filesDir), deps).doWork()

        assertEquals(emptyList<String>(), engine.subtitleRequests.map { it.code })
        val job = repository.current(4)
        assertEquals(DownloadJobEntity.STATE_CANCELLED, job.state)
        assertEquals(LegOutcome.CANCELLED.wireValue, job.videoOutcome)
        assertEquals(LegOutcome.CANCELLED.wireValue, job.subtitleOutcome)
        assertEquals(1, notifier.failures.size)
    }

    @Test
    fun a_stopped_worker_does_not_start_a_job() = runTest {
        val filesDir = Files.createTempDirectory("saaaveit-queue").toFile()
        val repository = FakeDownloadRepository().also { it.seed(testJob(5)) }
        val engine = FakeMediaEngine()
        val worker = buildWorker(
            workerContext(filesDir),
            testDeps(repository, filesDir, engine),
        )
        worker.stop(0)

        assertTrue(worker.doWork() is ListenableWorker.Result.Success)
        assertEquals(emptyList<String>(), engine.videoRequests.map { it.url })
        assertEquals(DownloadJobEntity.STATE_QUEUED, repository.current(5).state)
    }

    @Test
    fun process_death_resumes_only_the_leg_that_did_not_save() = runTest {
        val filesDir = Files.createTempDirectory("saaaveit-queue").toFile()
        val repository = FakeDownloadRepository().also {
            it.seed(
                testJob(
                    id = 6,
                    state = DownloadJobEntity.STATE_RUNNING,
                    videoOutcome = LegOutcome.OK.wireValue,
                    savedVideoUri = "content://documents/saved-video",
                    progress = ProgressMapper.SUBTITLE_ENTRY_PERCENT,
                ),
            )
        }
        val engine = FakeMediaEngine()
        val history = FakeHistoryRepository()
        val deps = testDeps(repository, filesDir, engine, history = history)

        buildWorker(workerContext(filesDir), deps).doWork()

        assertEquals(emptyList<String>(), engine.videoRequests.map { it.url })
        assertEquals(1, engine.subtitleRequests.size)
        val job = repository.current(6)
        assertEquals(DownloadJobEntity.STATE_DONE, job.state)
        assertEquals(LegOutcome.OK.wireValue, job.videoOutcome)
        assertEquals("content://documents/saved-video", job.savedVideoUri)
        assertEquals(1, history.records.size)
        assertEquals("subtitle", history.records.single().kind)
    }

    @Test
    fun progress_is_mapped_to_zero_to_eighty_five_then_enters_at_eighty_five() = runTest {
        val filesDir = Files.createTempDirectory("saaaveit-queue").toFile()
        val repository = FakeDownloadRepository().also { it.seed(testJob(7)) }
        val notifier = FakeNotifier()
        val deps = testDeps(repository, filesDir, notifier = notifier)

        buildWorker(workerContext(filesDir), deps).doWork()

        val progresses = notifier.foregroundJobs.filter { it.id == 7L }.map { it.progress }
        assertTrue(42 in progresses) // 50% of the video's 0..85 band
        assertTrue(progresses.all { it <= ProgressMapper.SUBTITLE_ENTRY_PERCENT || it == 100 })
        assertEquals(progresses.sorted(), progresses) // never goes backwards
        assertEquals(100, repository.current(7).progress)
    }

    @Test
    fun an_expired_saf_permission_is_flagged_and_the_subtitle_still_runs() = runTest {
        val filesDir = Files.createTempDirectory("saaaveit-queue").toFile()
        val repository = FakeDownloadRepository().also { it.seed(testJob(8)) }
        val saf = FakeSafOperations().also { it.granted = false }
        val engine = FakeMediaEngine()
        val deps = testDeps(repository, filesDir, engine, saf)

        buildWorker(workerContext(filesDir), deps).doWork()

        assertEquals(1, engine.videoRequests.size)
        assertEquals(1, engine.subtitleRequests.size)
        val job = repository.current(8)
        assertEquals(LegOutcome.FAILED.wireValue, job.videoOutcome)
        assertEquals(SafCopy.REPICK_REQUIRED, job.error)
        assertEquals(DownloadJobEntity.STATE_FAILED, job.state)
    }

    @Test
    fun engine_lines_infer_stage_and_capture_warn_notices() = runTest {
        val filesDir = Files.createTempDirectory("saaaveit-queue").toFile()
        val repository = FakeDownloadRepository().also { it.seed(testJob(9)) }
        val engine = FakeMediaEngine().also {
            it.videoLines = listOf(
                "[download] [audio] fetching audio",
                "[merger] Merging formats into \"out.mp4\"",
                "[warn] codec vp9 instead of av1",
            )
        }
        val deps = testDeps(repository, filesDir, engine)

        buildWorker(workerContext(filesDir), deps).doWork()

        val stages = repository.updates.filter { it.id == 9L }.map { it.stage }
        assertTrue(DownloadJobEntity.STAGE_AUDIO in stages)
        assertTrue(DownloadJobEntity.STAGE_MERGING in stages)
        assertEquals("codec vp9 instead of av1", repository.current(9).notice)
    }
}
