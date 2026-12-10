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
import io.saaaveit.app.domain.model.SubtitleRequest
import io.saaaveit.app.domain.model.SubtitleTrack
import io.saaaveit.app.domain.model.VideoProbe
import io.saaaveit.app.domain.model.VideoRequest
import io.saaaveit.app.engine.MediaEngine
import io.saaaveit.app.navigation.DownloadUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** Instrumented-test fakes: no network, no device, no live URL. */
private class NoopEngine : MediaEngine {
    override suspend fun inspect(url: String, cancel: () -> Boolean): InspectionResult =
        error("UI tests seed DownloadUiState directly")

    override suspend fun downloadVideo(
        req: VideoRequest,
        onLine: (String) -> Unit,
        onPercent: (Int) -> Unit,
        cancel: () -> Boolean,
    ): LegResult = LegResult.Cancelled

    override suspend fun downloadSubtitle(
        req: SubtitleRequest,
        onLine: (String) -> Unit,
        cancel: () -> Boolean,
    ): LegResult = LegResult.Cancelled

    override fun probeVideo(path: String): VideoProbe? = null

    override fun version(): String = "ui-fake"
}

private class NoopPreferences : PreferencesRepository {
    override val downloadTreeUri = MutableStateFlow("")
    override val filenameTemplate = MutableStateFlow("%(title)s [%(id)s]")
    override val defaultSubtitleMode = MutableStateFlow(DefaultSubtitleMode.NONE)
    override val theme = MutableStateFlow(AppTheme.DARK)
    override val accent = MutableStateFlow(AccentName.COBALT)
    override val comfortable = MutableStateFlow(false)
    override val reducedMotion = MutableStateFlow(false)
    override val lastFormatCodec = MutableStateFlow("")
    override val lastFormatResolution = MutableStateFlow(0)
    override val subtitlesEnabled = MutableStateFlow(false)

    override suspend fun setDownloadTreeUri(uri: String) = Unit

    override suspend fun setFilenameTemplate(template: String) = Unit

    override suspend fun setDefaultSubtitleMode(mode: DefaultSubtitleMode) = Unit

    override suspend fun setTheme(theme: AppTheme) = Unit

    override suspend fun setAccent(accent: AccentName) = Unit

    override suspend fun setComfortable(enabled: Boolean) = Unit

    override suspend fun setReducedMotion(enabled: Boolean) = Unit

    override suspend fun setLastFormat(codec: String, resolution: Int) {
        lastFormatCodec.value = codec
        lastFormatResolution.value = resolution
    }

    override suspend fun setSubtitlesEnabled(enabled: Boolean) {
        subtitlesEnabled.value = enabled
    }

    override suspend fun clearAll() = Unit
}

class NoopJobs : DownloadRepository {
    private val rows = MutableStateFlow<List<DownloadJobEntity>>(emptyList())
    val pending = MutableStateFlow(0)

    override fun observeJobs(): Flow<List<DownloadJobEntity>> = rows

    override fun observeJob(id: Long): Flow<DownloadJobEntity?> =
        MutableStateFlow(rows.value.firstOrNull { it.id == id })

    override suspend fun getJob(id: Long): DownloadJobEntity? = rows.value.firstOrNull { it.id == id }

    override suspend fun enqueue(job: DownloadJobEntity): Long = 1L

    override suspend fun update(job: DownloadJobEntity) = Unit

    override suspend fun delete(id: Long) = Unit

    override suspend fun nextQueued(): DownloadJobEntity? = null

    override fun observePendingCount(): Flow<Int> = pending

    override suspend fun findActiveDuplicate(
        videoIdOrUrl: String,
        formatSelector: String,
        subtitleLang: String,
    ): DownloadJobEntity? = null

    fun emit(vararg jobs: DownloadJobEntity) {
        rows.value = jobs.toList()
        pending.value = jobs.count { it.state == DownloadJobEntity.STATE_QUEUED }
    }
}

private class NoopController : DownloadJobController {
    override suspend fun enqueue(job: DownloadJobEntity): Long = 1L

    override suspend fun cancel(jobId: Long) = Unit

    override fun startQueue() = Unit
}

/** Build a ViewModel seeded with an exact state for deterministic UI tests. */
fun uiViewModel(
    state: DownloadUiState,
    jobs: NoopJobs = NoopJobs(),
): DownloadViewModel = DownloadViewModel(
    engine = NoopEngine(),
    preferences = NoopPreferences(),
    jobs = jobs,
    controller = NoopController(),
    ioDispatcher = Dispatchers.Default,
    initialState = state,
)

/** Inspection payload used by every UI state; mirrors the fixture vocabulary. */
fun uiInspection(subtitleCount: Int = 3): InspectionResult = InspectionResult(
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
    ).take(subtitleCount),
    defaultSubtitleTrack = null,
)

/** A ready-to-inspect state so cards are enabled in most test cases. */
fun inspectedState(): DownloadUiState = DownloadUiState(
    subtitlesEnabled = true,
    url = "https://host/watch?v=fixture",
    inspection = uiInspection(),
    selectedCodec = DownloadViewModel.CODEC_BEST,
    selectedResolution = 0,
    selectedFormat = uiInspection().formats.first(),
    saveTreeUri = "content://tree/Downloads",
)
