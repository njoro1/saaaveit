package io.saaaveit.app.ui.library

import app.cash.turbine.test
import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.db.HistoryEntity
import io.saaaveit.app.data.repository.HistoryRepository
import io.saaaveit.app.data.repository.PreferencesRepository
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import io.saaaveit.app.domain.model.DefaultSubtitleMode
import io.saaaveit.app.ui.download.FakeDownloadRepository
import io.saaaveit.app.ui.download.RecordingJobController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Authored in W2 for the single W4 gate — NOT executed during W0–W3
 * (ANDROID_PROGRESS.md rules). Fakes only: no device, no Room, no live URL.
 */
class LibraryViewModelTest {
    private val history = FakeHistoryRepository()
    private val prefs = FakePreferencesRepository()
    private val actions = FakeLibraryActions()
    private val jobs = FakeDownloadRepository()
    private val controller = RecordingJobController()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() =
        LibraryViewModel(history, prefs, actions, jobs, controller)

    @Test
    fun `history is newest first with cached thumbnail kind detail size and missing state`() = runTest {
        actions.existingUris.add("content://tree/video-new")
        actions.thumbnails["v-new"] = "/data/user/0/io.saaaveit.app/files/thumbs/v-new.png"
        history.emit(
            listOf(
                entity(uri = "content://tree/video-old", id = "v-old", epoch = 1_000L, detail = "VP9 720p"),
                entity(uri = "content://tree/video-new", id = "v-new", epoch = 3_000L, detail = "AV1 1080p"),
                entity(uri = "content://tree/sub", id = "v-sub", epoch = 2_000L, kind = "subtitle", detail = "Japanese · auto"),
            ),
        )

        viewModel().uiState.test {
            val state = awaitItem()
            assertFalse(state.isLoading)
            assertEquals(
                listOf("content://tree/video-new", "content://tree/sub", "content://tree/video-old"),
                state.rows.map { it.uri },
            )
            assertEquals("Video", state.rows[0].kindLabel)
            assertEquals("AV1 1080p", state.rows[0].detail)
            assertTrue(state.rows[0].exists)
            assertEquals("/data/user/0/io.saaaveit.app/files/thumbs/v-new.png", state.rows[0].thumbnailPath)
            assertEquals("Subtitle", state.rows[1].kindLabel)
            assertFalse(state.rows[1].exists)
            assertEquals(3, state.fileCount)
            assertTrue(state.canClear)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `select toggles the detail sheet and dismiss closes it`() = runTest {
        history.emit(listOf(entity(uri = "content://tree/a", epoch = 5_000L)))
        val vm = viewModel()
        vm.uiState.test {
            awaitItem()
            vm.select("content://tree/a")
            assertEquals("content://tree/a", awaitItem().selectedUri)
            vm.select("content://tree/a")
            assertEquals("", awaitItem().selectedUri)
            vm.select("content://tree/a")
            awaitItem()
            vm.dismissDetail()
            assertEquals("", awaitItem().selectedUri)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `clear history confirm dialog is explicit and clearing empties the list`() = runTest {
        history.emit(listOf(entity(uri = "content://tree/a", epoch = 5_000L)))
        val vm = viewModel()
        vm.uiState.test {
            awaitItem()
            vm.requestClearHistory()
            assertTrue(awaitItem().isClearDialogOpen)
            vm.dismissClearHistory()
            assertFalse(awaitItem().isClearDialogOpen)
            vm.requestClearHistory()
            awaitItem()
            vm.confirmClearHistory()
            val cleared = awaitItem()
            assertFalse(cleared.isClearDialogOpen)
            assertTrue(cleared.rows.isEmpty())
            assertFalse(cleared.canClear)
            assertEquals("Download history cleared.", cleared.statusMessage)
            assertEquals(1, history.clearCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `open reveal copy uri and open folder call the platform ports`() = runTest {
        actions.existingUris.add("content://tree/a")
        prefs.setDownloadTreeUri("content://com.android.externalstorage.documents/tree/primary%3AVideos")
        history.emit(listOf(entity(uri = "content://tree/a", epoch = 5_000L)))
        val vm = viewModel()
        val row = vm.uiState.value.rows.single()
        vm.open(row)
        vm.reveal(row)
        vm.copyUri(row)
        vm.openDownloadFolder()
        assertEquals(listOf("content://tree/a"), actions.opened)
        assertEquals(listOf("content://tree/a"), actions.revealed)
        assertEquals(listOf("content://tree/a"), actions.copied)
        assertEquals(
            listOf("content://com.android.externalstorage.documents/tree/primary%3AVideos"),
            actions.openedFolders,
        )
    }

    @Test
    fun `open is refused for a file missing from disk`() = runTest {
        history.emit(listOf(entity(uri = "content://tree/gone", epoch = 5_000L)))
        val vm = viewModel()
        vm.open(vm.uiState.value.rows.single())
        assertTrue(actions.opened.isEmpty())
        assertTrue(vm.uiState.value.statusMessage.contains("no longer on disk"))
    }

    @Test
    fun `redownload emits a request carrying source url kind and detail`() = runTest {
        history.emit(
            listOf(
                entity(
                    uri = "content://tree/v",
                    id = "v1",
                    epoch = 5_000L,
                    url = "https://video.example/watch?v=v1",
                    detail = "AV1 1080p",
                ),
            ),
        )
        val vm = viewModel()
        vm.redownloadRequests.test {
            vm.redownload(vm.uiState.value.rows.single())
            val request = awaitItem()
            assertEquals("https://video.example/watch?v=v1", request.url)
            assertEquals("video", request.kind)
            assertEquals("AV1 1080p", request.detail)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `redownload without a source url renders a structured failure banner`() = runTest {
        history.emit(listOf(entity(uri = "content://tree/v", epoch = 5_000L, url = "")))
        val vm = viewModel()
        vm.failure.test {
            awaitItem() // null
            vm.redownload(vm.uiState.value.rows.single())
            val banner = awaitItem()!!
            assertTrue(banner.active)
            assertEquals("Re-download failed", banner.title)
            assertTrue(banner.detail.contains("source URL"))
            assertTrue(banner.remediation.isNotBlank())
            vm.dismissFailure()
            assertEquals(null, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `queued and failed jobs surface as active jobs and failed job retries`() = runTest {
        jobs.emit(
            DownloadJobEntity(
                id = 7L,
                url = "https://host/watch?v=7",
                title = "Queued video",
                state = DownloadJobEntity.STATE_QUEUED,
                createdAt = 10L,
            ),
            DownloadJobEntity(
                id = 9L,
                url = "https://host/watch?v=9",
                title = "Broken video",
                state = DownloadJobEntity.STATE_FAILED,
                createdAt = 20L,
            ),
        )
        val vm = viewModel()
        vm.uiState.test {
            val state = awaitItem()
            assertEquals(2, state.activeJobs.size)
            val failed = state.activeJobs.first { it.id == 9L }
            assertTrue(failed.failed)
            assertEquals("Failed", failed.stateLabel)
            assertEquals("Waiting", state.activeJobs.first { it.id == 7L }.stateLabel)
            vm.redownloadRequests.test {
                vm.retryActiveJob(failed)
                assertEquals("https://host/watch?v=9", awaitItem().url)
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun entity(
        uri: String,
        epoch: Long,
        id: String = "id",
        kind: String = "video",
        detail: String = "Best (any)",
        url: String = "https://video.example/watch?v=id",
    ): HistoryEntity = HistoryEntity(
        uri = uri,
        kind = kind,
        title = "My video",
        videoId = id,
        url = url,
        detail = detail,
        sizeBytes = 2_500_000L,
        durationSec = 212L,
        whenEpoch = epoch,
    )
}

class FakeHistoryRepository : HistoryRepository {
    private val all = MutableStateFlow<List<HistoryEntity>>(emptyList())
    var clearCount: Int = 0
        private set

    override fun observeAll() = all.asStateFlow()

    override suspend fun get(uri: String) = all.value.firstOrNull { it.uri == uri }

    override suspend fun record(entry: HistoryEntity) {
        all.value = (all.value.filterNot { it.uri == entry.uri } + entry).take(HistoryEntity.MAX_ENTRIES)
    }

    override suspend fun recordAll(entries: List<HistoryEntity>) = entries.forEach { record(it) }

    override suspend fun remove(uri: String) {
        all.value = all.value.filterNot { it.uri == uri }
    }

    override suspend fun clear() {
        clearCount++
        all.value = emptyList()
    }

    fun emit(entries: List<HistoryEntity>) {
        all.value = entries
    }
}

class FakePreferencesRepository : PreferencesRepository {
    private val treeFlow = MutableStateFlow("")
    private val templateFlow = MutableStateFlow("%(title)s [%(id)s]")
    private val subtitleFlow = MutableStateFlow(DefaultSubtitleMode.NONE)
    private val themeFlow = MutableStateFlow(AppTheme.DARK)
    private val accentFlow = MutableStateFlow(AccentName.COBALT)
    private val comfortableFlow = MutableStateFlow(false)
    private val reducedMotionFlow = MutableStateFlow(false)
    var clearCount: Int = 0
        private set

    override val downloadTreeUri = treeFlow
    override val filenameTemplate = templateFlow
    override val defaultSubtitleMode = subtitleFlow
    override val theme = themeFlow
    override val accent = accentFlow
    override val comfortable = comfortableFlow
    override val reducedMotion = reducedMotionFlow
    override val lastFormatCodec = MutableStateFlow("")
    override val lastFormatResolution = MutableStateFlow(0)
    override val subtitlesEnabled = MutableStateFlow(false)

    override suspend fun setDownloadTreeUri(uri: String) { treeFlow.value = uri }

    override suspend fun setFilenameTemplate(value: String) { templateFlow.value = value }

    override suspend fun setDefaultSubtitleMode(value: DefaultSubtitleMode) { subtitleFlow.value = value }

    override suspend fun setTheme(value: AppTheme) { themeFlow.value = value }

    override suspend fun setAccent(value: AccentName) { accentFlow.value = value }

    override suspend fun setComfortable(value: Boolean) { comfortableFlow.value = value }

    override suspend fun setReducedMotion(value: Boolean) { reducedMotionFlow.value = value }

    override suspend fun setLastFormat(codec: String, resolution: Int) {
        lastFormatCodec.value = codec
        lastFormatResolution.value = resolution
    }

    override suspend fun setSubtitlesEnabled(enabled: Boolean) {
        subtitlesEnabled.value = enabled
    }

    override suspend fun clearAll() { clearCount++ }
}

class FakeLibraryActions : LibraryActions {
    val existingUris = mutableSetOf<String>()
    val thumbnails = mutableMapOf<String, String>()
    val opened = mutableListOf<String>()
    val revealed = mutableListOf<String>()
    val copied = mutableListOf<String>()
    val openedFolders = mutableListOf<String>()

    override fun open(uri: String): Boolean {
        opened.add(uri)
        return uri in existingUris
    }

    override fun reveal(uri: String): Boolean {
        revealed.add(uri)
        return true
    }

    override fun copyUri(uri: String) {
        copied.add(uri)
    }

    override fun openDownloadFolder(treeUri: String): Boolean {
        openedFolders.add(treeUri)
        return treeUri.isNotBlank()
    }

    override fun thumbnail(videoId: String, remoteUrl: String) = thumbnails[videoId].orEmpty()

    override fun exists(uri: String) = uri in existingUris
}
