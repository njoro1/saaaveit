package io.saaaveit.app.ui.download

import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.data.repository.PreferencesRepository
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import io.saaaveit.app.domain.model.DefaultSubtitleMode
import io.saaaveit.app.domain.model.FormatOption
import io.saaaveit.app.domain.model.InspectionResult
import io.saaaveit.app.domain.model.LegResult
import io.saaaveit.app.domain.model.SubtitleKind
import io.saaaveit.app.domain.model.SubtitleTrack
import io.saaaveit.app.domain.model.VideoProbe
import io.saaaveit.app.domain.model.VideoRequest
import io.saaaveit.app.engine.MediaEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * `Dispatchers.Main` is unavailable in a plain JVM unit test without this.
 * Tests pass [dispatcher] to `runTest` so virtual time applies to both the
 * ViewModel's debounce and its engine coroutine.
 */
class MainDispatcherRule(
    val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

/** In-memory engine stub; no network, no device, no fixtures file access. */
class FakeMediaEngine : MediaEngine {
    var result: InspectionResult = fixtureInspection()
    var failure: Throwable? = null

    /** Per-URL hook for generation-token tests (may suspend). */
    var inspectHook: (suspend (String) -> InspectionResult)? = null
    val inspected: MutableList<String> = mutableListOf()

    override suspend fun inspect(url: String, cancel: () -> Boolean): InspectionResult {
        inspected += url
        failure?.let { throw it }
        return inspectHook?.invoke(url) ?: result
    }

    override suspend fun downloadVideo(
        req: VideoRequest,
        onLine: (String) -> Unit,
        onPercent: (Int) -> Unit,
        cancel: () -> Boolean,
    ): LegResult = LegResult.Ok("staging/video.mp4")

    override suspend fun downloadSubtitle(
        req: io.saaaveit.app.domain.model.SubtitleRequest,
        onLine: (String) -> Unit,
        cancel: () -> Boolean,
    ): LegResult = LegResult.Ok("staging/sub.srt")

    override fun probeVideo(path: String): VideoProbe? = VideoProbe("vp9", 720)

    override fun version(): String = "fake-1"
}

class FakePreferencesRepository : PreferencesRepository {
    override val downloadTreeUri = MutableStateFlow("")
    override val filenameTemplate = MutableStateFlow("%(title)s [%(id)s]")
    override val defaultSubtitleMode = MutableStateFlow(DefaultSubtitleMode.NONE)
    override val theme = MutableStateFlow(AppTheme.DARK)
    override val accent = MutableStateFlow(AccentName.COBALT)
    override val comfortable = MutableStateFlow(false)
    override val reducedMotion = MutableStateFlow(false)
    override val lastFormatCodec = MutableStateFlow("")

    // VM unit tests exercise subtitle preselection, so the fake defaults on;
    // production DataStore defaults off.
    override val subtitlesEnabled = MutableStateFlow(true)
    override val lastFormatResolution = MutableStateFlow(0)

    override suspend fun setDownloadTreeUri(uri: String) {
        downloadTreeUri.value = uri
    }

    override suspend fun setFilenameTemplate(template: String) {
        filenameTemplate.value = template
    }

    override suspend fun setDefaultSubtitleMode(mode: DefaultSubtitleMode) {
        defaultSubtitleMode.value = mode
    }

    override suspend fun setTheme(theme: AppTheme) {
        this.theme.value = theme
    }

    override suspend fun setAccent(accent: AccentName) {
        this.accent.value = accent
    }

    override suspend fun setComfortable(enabled: Boolean) {
        comfortable.value = enabled
    }

    override suspend fun setReducedMotion(enabled: Boolean) {
        reducedMotion.value = enabled
    }

    override suspend fun setLastFormat(codec: String, resolution: Int) {
        lastFormatCodec.value = codec
        lastFormatResolution.value = resolution
    }

    override suspend fun setSubtitlesEnabled(enabled: Boolean) {
        subtitlesEnabled.value = enabled
    }

    override suspend fun clearAll() = Unit
}

class FakeDownloadRepository : DownloadRepository {
    private val rows = MutableStateFlow<List<DownloadJobEntity>>(emptyList())
    val pending = MutableStateFlow(0)
    private var nextId = 1L

    override fun observeJobs(): Flow<List<DownloadJobEntity>> = rows

    override fun observeJob(id: Long): Flow<DownloadJobEntity?> =
        MutableStateFlow(rows.value.firstOrNull { it.id == id })

    override suspend fun getJob(id: Long): DownloadJobEntity? = rows.value.firstOrNull { it.id == id }

    override suspend fun enqueue(job: DownloadJobEntity): Long {
        val id = nextId++
        rows.value = rows.value + job.copy(id = id)
        pending.value = rows.value.count { it.state == DownloadJobEntity.STATE_QUEUED }
        return id
    }

    override suspend fun update(job: DownloadJobEntity) {
        rows.value = rows.value.map { if (it.id == job.id) job else it }
        pending.value = rows.value.count { it.state == DownloadJobEntity.STATE_QUEUED }
    }

    override suspend fun delete(id: Long) {
        rows.value = rows.value.filterNot { it.id == id }
        pending.value = rows.value.count { it.state == DownloadJobEntity.STATE_QUEUED }
    }

    override suspend fun nextQueued(): DownloadJobEntity? =
        rows.value.firstOrNull { it.state == DownloadJobEntity.STATE_QUEUED }

    override fun observePendingCount(): Flow<Int> = pending

    override suspend fun findActiveDuplicate(
        videoIdOrUrl: String,
        formatSelector: String,
        subtitleLang: String,
    ): DownloadJobEntity? = null

    /** Test helper: publish a job snapshot straight into the observed flow. */
    fun emit(vararg jobs: DownloadJobEntity) {
        rows.value = jobs.toList()
        pending.value = jobs.count { it.state == DownloadJobEntity.STATE_QUEUED }
    }
}

class RecordingJobController : DownloadJobController {
    val enqueued = mutableListOf<DownloadJobEntity>()
    val cancelled = mutableListOf<Long>()
    var startCalls = 0

    override suspend fun enqueue(job: DownloadJobEntity): Long {
        enqueued += job
        return 42L
    }

    override suspend fun cancel(jobId: Long) {
        cancelled += jobId
    }

    override fun startQueue() {
        startCalls++
    }
}

// ------------------------------------------------------------------ fixtures

/** Compact, deterministic inspection payload mirroring the recorded fixtures. */
fun fixtureInspection(): InspectionResult = InspectionResult(
    title = "Fixture video",
    videoId = "vid-001",
    thumbnail = "https://img.example/vid-001.jpg",
    duration = 372,
    uploader = "Fixture channel",
    language = "ja",
    codecs = listOf("av1", "vp9", "h264"),
    resolutions = listOf(1080, 720, 0),
    formats = listOf(
        FormatOption("best", "best", 0, "webm", null, null, false, "Best (any)"),
        FormatOption("v:401+a:140", "av1", 1080, "mp4", 60, 250_000_000L, true, "AV1 1080p"),
        FormatOption("v:303+a:140", "vp9", 720, "webm", 30, 120_000_000L, true, "VP9 720p"),
        FormatOption("v:22", "h264", 720, "mp4", 30, 90_000_000L, false, "H.264 720p"),
    ),
    subtitleTracks = listOf(
        SubtitleTrack("ja", "Japanese", SubtitleKind.MANUAL, "Japanese · manual", true),
        SubtitleTrack("ja", "Japanese", SubtitleKind.AUTO, "Japanese · auto", true),
        SubtitleTrack("en", "English", SubtitleKind.MANUAL, "English · manual", false),
    ),
    defaultSubtitleTrack = null,
)

/** ViewModel wired to the in-memory fakes; authoring-only, never shipped. */
fun testViewModel(
    engine: FakeMediaEngine = FakeMediaEngine(),
    preferences: FakePreferencesRepository = FakePreferencesRepository(),
    jobs: FakeDownloadRepository = FakeDownloadRepository(),
    controller: RecordingJobController = RecordingJobController(),
    initialState: io.saaaveit.app.navigation.DownloadUiState =
        io.saaaveit.app.navigation.DownloadUiState(),
    dispatcher: CoroutineDispatcher = UnconfinedTestDispatcher(),
): DownloadViewModel = DownloadViewModel(
    engine = engine,
    preferences = preferences,
    jobs = jobs,
    controller = controller,
    ioDispatcher = dispatcher,
    initialState = initialState,
)
