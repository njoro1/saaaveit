package io.saaaveit.app.ui.download

import app.cash.turbine.test
import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.domain.model.DefaultSubtitleMode
import io.saaaveit.app.domain.model.LegOutcome
import io.saaaveit.app.domain.model.SubtitleKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * ViewModel behaviour authored for W4. No engine implementation, repository,
 * device or live URL is involved — only the frozen contracts and in-memory
 * fakes from [DownloadTestFakes].
 */
class DownloadViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @Test
    fun `empty state is blocked and cannot download`() = runTest(main.dispatcher) {
        val vm = testViewModel(dispatcher = main.dispatcher)
        vm.state.test {
            val initial = awaitItem()
            assertEquals("", initial.url)
            assertNull(initial.inspection)
            assertFalse(initial.canDownload)

            vm.onUrlChanged("")
            // StateFlow deduplicates when the reset state equals the initial state.
            val cleared = runCatching { awaitItem() }.getOrDefault(vm.state.value)
            assertTrue(cleared.blockedReason.isNotBlank())
            assertFalse(cleared.canDownload)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `url edit resets inspection and debounces by 600ms`() = runTest(main.dispatcher) {
        val engine = FakeMediaEngine()
        val vm = testViewModel(engine = engine, dispatcher = main.dispatcher)
        vm.state.test {
            awaitItem()
            vm.onUrlChanged("https://host/watch?v=1")
            val typed = awaitItem()
            assertEquals("https://host/watch?v=1", typed.url)
            assertNull(typed.inspection)

            advanceTimeBy(DownloadViewModel.INSPECTION_DEBOUNCE_MS - 1)
            assertEquals(0, engine.inspected.size)
            advanceTimeBy(2)
            assertEquals(listOf("https://host/watch?v=1"), engine.inspected)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `enter inspects immediately and cancels pending debounce`() = runTest(main.dispatcher) {
        val engine = FakeMediaEngine()
        val vm = testViewModel(engine = engine, dispatcher = main.dispatcher)
        vm.onUrlChanged("https://host/watch?v=2")
        advanceTimeBy(100)
        vm.onInspectClicked()
        advanceTimeBy(DownloadViewModel.INSPECTION_DEBOUNCE_MS + 1)
        assertEquals(1, engine.inspected.size)
    }

    @Test
    fun `generation token drops a stale inspection result`() = runTest(main.dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val engine = FakeMediaEngine().apply {
            inspectHook = { url ->
                if (url.endsWith("/A")) {
                    gate.await()
                    fixtureInspection().copy(title = "stale")
                } else {
                    fixtureInspection().copy(title = "fresh")
                }
            }
        }
        val vm = testViewModel(engine = engine, dispatcher = main.dispatcher)

        vm.onUrlChanged("https://host/A")
        advanceTimeBy(DownloadViewModel.INSPECTION_DEBOUNCE_MS + 1)
        vm.onUrlChanged("https://host/B")
        advanceTimeBy(DownloadViewModel.INSPECTION_DEBOUNCE_MS + 1)
        gate.complete(Unit)

        val final = vm.state.first { it.inspection?.title == "fresh" }
        assertEquals("fresh", final.inspection!!.title)
        assertFalse(final.isInspecting)
        assertEquals(1, engine.inspected.count { it == "https://host/A" })
    }

    @Test
    fun `inspection preselects best format and track per default mode`() =
        runTest(main.dispatcher) {
            val prefs = FakePreferencesRepository().apply {
                defaultSubtitleMode.value = DefaultSubtitleMode.ORIGINAL
            }
            val vm = testViewModel(preferences = prefs, dispatcher = main.dispatcher)

            vm.onUrlChanged("https://host/watch?v=3")
            advanceTimeBy(DownloadViewModel.INSPECTION_DEBOUNCE_MS + 1)

            val s = vm.state.first { it.inspection != null && !it.isInspecting }
            assertEquals("best", s.selectedCodec)
            assertEquals(0, s.selectedResolution)
            assertEquals("best", s.selectedFormat?.key)
            // Manual original wins over the auto original for the same code.
            assertEquals("ja|manual", s.selectedTrackId)
            assertEquals(SubtitleKind.MANUAL, s.selectedTrack?.kind)
        }

    @Test
    fun `auto default selects auto track even when a manual track shares its code`() =
        runTest(main.dispatcher) {
            val prefs = FakePreferencesRepository().apply {
                defaultSubtitleMode.value = DefaultSubtitleMode.AUTO
            }
            val vm = testViewModel(preferences = prefs, dispatcher = main.dispatcher)
            vm.onUrlChanged("https://host/watch?v=4")
            advanceTimeBy(DownloadViewModel.INSPECTION_DEBOUNCE_MS + 1)
            val s = vm.state.first { it.inspection != null && !it.isInspecting }
            assertEquals("ja|auto", s.selectedTrackId)
            assertEquals(SubtitleKind.AUTO, s.selectedTrack?.kind)
        }

    @Test
    fun `none default leaves no subtitle selected`() = runTest(main.dispatcher) {
        val vm = testViewModel(dispatcher = main.dispatcher)
        vm.onUrlChanged("https://host/watch?v=5")
        advanceTimeBy(DownloadViewModel.INSPECTION_DEBOUNCE_MS + 1)
        val s = vm.state.first { it.inspection != null && !it.isInspecting }
        assertEquals("", s.selectedTrackId)
        assertNull(s.selectedTrack)
    }

    @Test
    fun `dropdowns and format table write one shared selection`() = runTest(main.dispatcher) {
        val vm = testViewModel(dispatcher = main.dispatcher)
        vm.onUrlChanged("https://host/watch?v=6")
        advanceTimeBy(DownloadViewModel.INSPECTION_DEBOUNCE_MS + 1)
        vm.state.first { it.inspection != null }

        vm.onCodecSelected("vp9")
        val afterCodec = vm.state.value
        assertEquals("vp9", afterCodec.selectedCodec)
        assertEquals("v:303+a:140", afterCodec.selectedFormat?.key)
        assertEquals(720, afterCodec.selectedResolution)

        vm.onResolutionSelected(1080)
        assertEquals("av1", vm.state.value.selectedCodec)
        assertEquals("v:401+a:140", vm.state.value.selectedFormat?.key)

        // Table click writes the very same three fields.
        vm.onFormatSelected(fixtureInspection().formats[3])
        val afterTable = vm.state.value
        assertEquals("h264", afterTable.selectedCodec)
        assertEquals(720, afterTable.selectedResolution)
        assertEquals("v:22", afterTable.selectedFormat?.key)
    }

    @Test
    fun `best codec with explicit height picks the largest stream at that height`() =
        runTest(main.dispatcher) {
            val vm = testViewModel(dispatcher = main.dispatcher)
            vm.onUrlChanged("https://host/watch?v=6b")
            advanceTimeBy(DownloadViewModel.INSPECTION_DEBOUNCE_MS + 1)
            vm.state.first { it.inspection != null }

            // Codec is still "Best" after inspection; an explicit quality
            // pick must resolve to that height, not snap back to Best.
            vm.onResolutionSelected(720)
            val s = vm.state.value
            assertEquals(720, s.selectedResolution)
            assertEquals("v:303+a:140", s.selectedFormat?.key)
        }

    @Test
    fun `subtitle selection carries code and kind and rejects unknown ids`() =
        runTest(main.dispatcher) {
            val vm = testViewModel(dispatcher = main.dispatcher)
            vm.onUrlChanged("https://host/watch?v=7")
            advanceTimeBy(DownloadViewModel.INSPECTION_DEBOUNCE_MS + 1)
            vm.state.first { it.inspection != null }

            vm.onTrackSelected("ja|auto")
            assertEquals("ja|auto", vm.state.value.selectedTrackId)
            assertEquals(SubtitleKind.AUTO, vm.state.value.selectedTrack?.kind)

            vm.onTrackSelected("ja|manual")
            assertEquals(SubtitleKind.MANUAL, vm.state.value.selectedTrack?.kind)

            vm.onTrackSelected("de|auto")
            assertEquals("ja|manual", vm.state.value.selectedTrackId)
            assertTrue(vm.state.value.selectionError.contains("Unknown"))
        }

    @Test
    fun `folder pick unblocks the primary action`() = runTest(main.dispatcher) {
        val prefs = FakePreferencesRepository()
        val vm = testViewModel(preferences = prefs, dispatcher = main.dispatcher)
        vm.onUrlChanged("https://host/watch?v=8")
        advanceTimeBy(DownloadViewModel.INSPECTION_DEBOUNCE_MS + 1)
        vm.state.first { it.inspection != null }
        assertTrue(vm.state.value.blockedReason.contains("folder"))
        assertFalse(vm.canRunPrimaryAction())

        vm.onFolderPicked("content://com.android.externalstorage/tree/root")
        assertEquals("content://com.android.externalstorage/tree/root", vm.state.value.saveTreeUri)
        assertEquals("", vm.state.value.blockedReason)
        assertTrue(vm.canRunPrimaryAction())
    }

    @Test
    fun `inspection failure is exposed in state and blocks download`() = runTest(main.dispatcher) {
        val engine = FakeMediaEngine().apply { failure = RuntimeException("host refused") }
        val vm = testViewModel(engine = engine, dispatcher = main.dispatcher)
        vm.onUrlChanged("https://host/watch?v=9")
        advanceTimeBy(DownloadViewModel.INSPECTION_DEBOUNCE_MS + 1)
        val s = vm.state.first { it.infoError.isNotBlank() }
        assertEquals("host refused", s.infoError)
        assertFalse(s.isInspecting)
        assertTrue(s.blockedReason.contains("host refused"))
    }

    @Test
    fun `primary action modes follow running queued and completed facts`() =
        runTest(main.dispatcher) {
            val prefs = FakePreferencesRepository().apply {
                downloadTreeUri.value = "content://tree"
            }
            val jobs = FakeDownloadRepository()
            val vm = testViewModel(
                preferences = prefs,
                jobs = jobs,
                dispatcher = main.dispatcher,
            )
            vm.onUrlChanged("https://host/watch?v=10")
            advanceTimeBy(DownloadViewModel.INSPECTION_DEBOUNCE_MS + 1)
            val s0 = vm.state.first { it.inspection != null && !it.isInspecting }
            assertEquals(DownloadPrimaryAction.DOWNLOAD, vm.primaryAction())

            jobs.emit(
                DownloadJobEntity(
                    id = 9,
                    url = s0.url,
                    videoId = s0.inspection!!.videoId,
                    kind = DownloadViewModel.KIND_VIDEO,
                    codec = s0.selectedCodec,
                    resolution = s0.selectedResolution.toString(),
                    state = DownloadJobEntity.STATE_RUNNING,
                    stage = DownloadJobEntity.STAGE_MERGING,
                    progress = 50,
                    saveTreeUri = "content://tree",
                ),
            )
            // The running job IS the video on screen: no queueing duplicates.
            assertEquals(DownloadPrimaryAction.DOWNLOADING, vm.primaryAction())
            assertFalse(vm.canRunPrimaryAction())
            assertTrue(vm.state.value.indeterminate)
            assertEquals(50, vm.state.value.percent)

            jobs.emit(
                DownloadJobEntity(
                    id = 12,
                    url = "https://host/watch?v=other",
                    videoId = "other-video",
                    kind = DownloadViewModel.KIND_VIDEO,
                    state = DownloadJobEntity.STATE_RUNNING,
                    stage = DownloadJobEntity.STAGE_VIDEO,
                    progress = 10,
                    saveTreeUri = "content://tree",
                ),
            )
            assertEquals(DownloadPrimaryAction.QUEUE, vm.primaryAction())

            jobs.emit(
                DownloadJobEntity(
                    id = 9,
                    url = s0.url,
                    kind = DownloadViewModel.KIND_VIDEO,
                    state = DownloadJobEntity.STATE_DONE,
                    videoOutcome = LegOutcome.OK.wireValue,
                    subtitleOutcome = LegOutcome.SKIPPED.wireValue,
                    saveTreeUri = "content://tree",
                ),
                DownloadJobEntity(id = 10, state = DownloadJobEntity.STATE_QUEUED),
            )
            // No running job + pending work -> start wins over completed.
            assertEquals(DownloadPrimaryAction.START, vm.primaryAction())
            assertTrue(vm.canRunPrimaryAction())

            jobs.emit(
                DownloadJobEntity(
                    id = 11,
                    url = s0.url,
                    videoId = s0.inspection!!.videoId,
                    kind = DownloadViewModel.KIND_VIDEO,
                    codec = s0.selectedCodec,
                    resolution = s0.selectedResolution.toString(),
                    state = DownloadJobEntity.STATE_DONE,
                    videoOutcome = LegOutcome.OK.wireValue,
                    subtitleOutcome = LegOutcome.SKIPPED.wireValue,
                    saveTreeUri = "content://tree",
                ),
            )
            assertEquals(DownloadPrimaryAction.COMPLETED, vm.primaryAction())
            assertFalse(vm.canRunPrimaryAction())
        }

    @Test
    fun `fetch subtitle only snapshots kind and clears format selector`() =
        runTest(main.dispatcher) {
            val controller = RecordingJobController()
            val vm = testViewModel(controller = controller, dispatcher = main.dispatcher)
            vm.onUrlChanged("https://host/watch?v=11")
            advanceTimeBy(DownloadViewModel.INSPECTION_DEBOUNCE_MS + 1)
            vm.onTrackSelected("ja|auto")

            vm.fetchSubtitleOnly()
            val job = controller.enqueued.single()
            assertEquals(DownloadViewModel.KIND_SUBTITLE, job.kind)
            assertEquals("", job.formatSelector)
            assertEquals("ja", job.subtitleLang)
            assertEquals("auto", job.subtitleKind)
            assertTrue(job.subtitleLegWanted)
        }

    @Test
    fun `download snapshots the committed format key`() = runTest(main.dispatcher) {
        val controller = RecordingJobController()
        val vm = testViewModel(controller = controller, dispatcher = main.dispatcher)
        vm.onUrlChanged("https://host/watch?v=12")
        advanceTimeBy(DownloadViewModel.INSPECTION_DEBOUNCE_MS + 1)
        vm.onFormatSelected(fixtureInspection().formats[1])

        vm.runPrimaryAction()
        val job = controller.enqueued.single()
        assertEquals("v:401+a:140", job.formatSelector)
        assertEquals("av1", job.codec)
        assertEquals("1080", job.resolution)
        assertEquals("AV1 1080p", job.formatLabel)
    }

    @Test
    fun `job outcomes and saved uris are surfaced on the state`() = runTest(main.dispatcher) {
        val jobs = FakeDownloadRepository()
        val vm = testViewModel(jobs = jobs, dispatcher = main.dispatcher)
        jobs.emit(
            DownloadJobEntity(
                id = 13,
                state = DownloadJobEntity.STATE_DONE,
                videoOutcome = LegOutcome.OK.wireValue,
                subtitleOutcome = LegOutcome.FAILED.wireValue,
                savedVideoUri = "content://tree/video.mp4",
                error = "429 too many requests",
            ),
        )
        val s = vm.state.first { it.savedVideoUri.isNotBlank() }
        assertEquals(LegOutcome.OK.wireValue, s.videoOutcome)
        assertEquals(LegOutcome.FAILED.wireValue, s.subtitleOutcome)
        assertNotNull(s.failure)
        assertEquals(true, s.failure?.active)
        assertTrue(s.statusMessage.contains("Saved video"))
    }

    @Test
    fun `cancel delegates to the controller`() = runTest(main.dispatcher) {
        val controller = RecordingJobController()
        val jobs = FakeDownloadRepository()
        val vm = testViewModel(controller = controller, jobs = jobs, dispatcher = main.dispatcher)
        jobs.emit(
            DownloadJobEntity(
                id = 14,
                state = DownloadJobEntity.STATE_RUNNING,
                stage = DownloadJobEntity.STAGE_VIDEO,
            ),
        )
        vm.cancel()
        assertEquals(listOf(14L), controller.cancelled)
        assertEquals("Download cancelled.", vm.state.value.statusMessage)
    }
}
