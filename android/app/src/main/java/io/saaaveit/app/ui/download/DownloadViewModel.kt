package io.saaaveit.app.ui.download

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.data.repository.PreferencesRepository
import io.saaaveit.app.domain.model.DefaultSubtitleMode
import io.saaaveit.app.domain.model.FailureCode
import io.saaaveit.app.domain.model.FormatOption
import io.saaaveit.app.domain.model.InspectionResult
import io.saaaveit.app.domain.model.LegOutcome
import io.saaaveit.app.domain.model.SubtitleKind
import io.saaaveit.app.domain.model.SubtitleTrack
import io.saaaveit.app.engine.MediaEngine
import io.saaaveit.app.navigation.DownloadPrimaryAction
import io.saaaveit.app.navigation.DownloadUiState
import io.saaaveit.app.navigation.FailureBannerUi
import io.saaaveit.app.ui.theme.Tokens
import io.saaaveit.app.util.FilenameTemplate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/**
 * The single state owner for the Download screen (desktop `DownloaderBridge`).
 *
 * Contract rules implemented here:
 *  - URL editing resets every derived fact and re-inspects after a 600 ms
 *    debounce. Enter calls [onInspectClicked] immediately.
 *  - A monotonically increasing generation token drops stale inspection
 *    results; a superseded inspect is never published as an error.
 *  - Codec dropdown, resolution dropdown and the format table all read and
 *    write ONE selection ([DownloadUiState.selectedCodec],
 *    [DownloadUiState.selectedResolution], [DownloadUiState.selectedFormat]) —
 *    the `BoundComboBox` invariant (UI_FUNCTIONAL_SURFACES.md §5.2).
 *  - Subtitle selection carries `code|kind` in [DownloadUiState.selectedTrackId]
 *    and the full [DownloadUiState.selectedTrack]; a bare code never resolves
 *    a track.
 *  - The primary action is derived from live queue facts (download / queue /
 *    start / completed) exactly as desktop `primaryAction` does.
 *
 * Open so [HiltDownloadViewModel] can supply the Hilt-created dependencies while
 * previews and Compose/JUnit tests keep constructing this class directly with a
 * deterministic dispatcher and seed state.
 */
@Suppress("LargeClass")
open class DownloadViewModel(
    private val engine: MediaEngine,
    private val preferences: PreferencesRepository,
    private val jobs: DownloadRepository,
    private val controller: DownloadJobController,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** Deterministic seed for previews, Compose tests and snapshot cases. */
    initialState: DownloadUiState = DownloadUiState(),
) : ViewModel() {
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<DownloadUiState> = _state.asStateFlow()

    private val generation = AtomicInteger(0)
    private var debounceJob: Job? = null
    private var defaultSubtitleMode: DefaultSubtitleMode = DefaultSubtitleMode.NONE
    private var subtitlesEnabledPref: Boolean = false
    private var filenameTemplate: String = DEFAULT_FILENAME_TEMPLATE
    private var queueNote: String = ""
    private var rememberedCodec: String = ""
    private var rememberedResolution: Int = RESOLUTION_BEST
    private var lastTerminalJob: DownloadJobEntity? = null

    /**
     * When a caller seeds an exact [DownloadUiState] (Compose tests and
     * snapshots), the first emission of each persisted flow must not overwrite
     * that seed with repository defaults. Real app use always starts from the
     * empty state and applies every emission.
     */
    private val seededForUi = initialState != DownloadUiState()

    init {
        viewModelScope.launch {
            var first = true
            preferences.defaultSubtitleMode.collect { mode ->
                defaultSubtitleMode = mode
                if (first && seededForUi) {
                    first = false
                    return@collect
                }
                first = false
                _state.value.inspection?.let { info ->
                    val track = preselectedTrack(info, mode)
                    _state.update {
                        it.copy(selectedTrackId = track?.selectionId ?: "", selectedTrack = track)
                    }
                }
            }
        }
        viewModelScope.launch {
            var first = true
            preferences.subtitlesEnabled.collect { enabled ->
                subtitlesEnabledPref = enabled
                if (first && seededForUi) {
                    first = false
                    return@collect
                }
                first = false
                _state.update { s ->
                    if (enabled) {
                        s.copy(subtitlesEnabled = true)
                    } else {
                        s.copy(subtitlesEnabled = false, selectedTrackId = "", selectedTrack = null)
                    }
                }
                _state.value.inspection?.let { info ->
                    if (enabled) {
                        val track = preselectedTrack(info, defaultSubtitleMode)
                        _state.update { it.copy(selectedTrackId = track?.selectionId ?: "", selectedTrack = track) }
                    }
                }
                refreshAlreadyDownloaded()
                refreshBlockedReason()
            }
        }
        viewModelScope.launch {
            var first = true
            preferences.downloadTreeUri.collect { uri ->
                if (first && seededForUi) {
                    first = false
                    return@collect
                }
                first = false
                _state.update { it.copy(saveTreeUri = uri) }
                refreshBlockedReason()
            }
        }
        viewModelScope.launch {
            preferences.filenameTemplate.collect { template ->
                filenameTemplate = template.ifBlank { FilenameTemplate.DEFAULT }
            }
        }
        viewModelScope.launch {
            var first = true
            preferences.lastFormatCodec.collect { codec ->
                rememberedCodec = codec
                if (first && seededForUi) {
                    first = false
                    return@collect
                }
                first = false
                represelectRememberedFormat()
            }
        }
        viewModelScope.launch {
            var first = true
            preferences.lastFormatResolution.collect { resolution ->
                rememberedResolution = resolution
                if (first && seededForUi) {
                    first = false
                    return@collect
                }
                first = false
                represelectRememberedFormat()
            }
        }
        viewModelScope.launch {
            var first = true
            jobs.observePendingCount().collect { count ->
                if (first && seededForUi) {
                    first = false
                    return@collect
                }
                first = false
                queueNote =
                    if (count > 0 && !_state.value.isDownloading) {
                        "$count job(s) waiting."
                    } else {
                        ""
                    }
                // The count lives in the one StateFlow (Routes.DownloadUiState)
                // so the button's meaning is derivable by the screen and tests.
                _state.update { composeStatusInto(it.copy(pendingCount = count)) }
            }
        }
        viewModelScope.launch {
            var first = true
            jobs.observeJobs().collect { list ->
                if (first && seededForUi) {
                    first = false
                    return@collect
                }
                applyJobs(list)
            }
        }
    }

    // ------------------------------------------------------------------ URL

    /** Typed URL: reset all inspection facts, then debounce the next inspect. */
    fun onUrlChanged(value: String) {
        debounceJob?.cancel()
        _state.update { s ->
            s.copy(
                url = value,
                isInspecting = false,
                inspection = null,
                infoError = "",
                selectedCodec = CODEC_BEST,
                selectedResolution = RESOLUTION_BEST,
                selectedFormat = null,
                selectionError = "",
                // A cached image belongs to the previous video; never show it on
                // the newly typed URL before its own thumbnail has been cached.
                cachedThumbnailPath = "",
                selectedTrackId = "",
                selectedTrack = null,
                videoOutcome = "",
                subtitleOutcome = "",
                savedVideoUri = "",
                savedSubtitleUri = "",
                failure = null,
                // isDownloading / activeJobId / stage / progress / notice
                // belong to the running job, not the form: typing a new URL must
                // not turn "Add to queue" back into "Download" mid-flight.
                statusMessage = "",
                statusState = Tokens.StatusMarkState.UNCHECKED,
            )
        }
        refreshBlockedReason()
        if (value.isBlank()) return
        debounceJob =
            viewModelScope.launch {
                delay(INSPECTION_DEBOUNCE_MS)
                inspect(value)
            }
    }

    fun onClearUrl() = onUrlChanged("")

    /** Enter / Inspect button: skip the debounce and inspect immediately. */
    fun onInspectClicked() {
        debounceJob?.cancel()
        inspect(_state.value.url)
    }

    @Suppress("LongMethod")
    private fun inspect(url: String) {
        if (url.isBlank()) {
            _state.update {
                it.copy(
                    infoError = "Paste a video URL first.",
                    statusState = Tokens.StatusMarkState.ERROR,
                )
            }
            refreshBlockedReason()
            return
        }
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            _state.update {
                it.copy(
                    infoError = "That doesn't look like a video link. Paste a full URL starting with https://.",
                    statusState = Tokens.StatusMarkState.ERROR,
                )
            }
            refreshBlockedReason()
            return
        }
        val token = generation.incrementAndGet()
        _state.update {
            it.copy(
                isInspecting = true,
                infoError = "",
                selectionError = "",
                statusState = Tokens.StatusMarkState.UNCHECKED,
            )
        }
        viewModelScope.launch {
            try {
                val result =
                    withContext(ioDispatcher) {
                        engine.inspect(url) { generation.get() != token }
                    }
                if (generation.get() != token) return@launch // stale: drop silently
                if (result.formats.isEmpty()) {
                    _state.update {
                        it.copy(
                            isInspecting = false,
                            infoError = "No formats were found for this video.",
                            statusState = Tokens.StatusMarkState.ERROR,
                        )
                    }
                    refreshBlockedReason()
                    return@launch
                }
                applyInspection(result)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                if (generation.get() != token) return@launch
                val message = t.message?.takeIf { it.isNotBlank() } ?: "Inspection failed."
                _state.update {
                    it.copy(
                        isInspecting = false,
                        infoError = message,
                        statusState = Tokens.StatusMarkState.ERROR,
                    )
                }
                refreshBlockedReason()
            }
        }
    }

    private fun rememberedSelection(info: InspectionResult): FormatOption? {
        val codec =
            rememberedCodec.takeIf {
                it.isNotBlank() && (it == CODEC_BEST || it in info.codecs)
            } ?: CODEC_BEST
        val heights = info.resolutionsFor(codec)
        val height =
            when {
                rememberedResolution == RESOLUTION_BEST -> RESOLUTION_BEST
                heights.contains(rememberedResolution) -> rememberedResolution
                else -> heights.filter { it <= rememberedResolution }.maxOrNull()
                    ?: heights.maxOrNull()
                    ?: RESOLUTION_BEST
            }
        return info.resolveFormat(codec, height)
    }

    private fun represelectRememberedFormat() {
        val info = _state.value.inspection ?: return
        val format = rememberedSelection(info) ?: return
        _state.update {
            it.copy(
                selectedCodec = format.codec,
                selectedResolution = format.height,
                selectedFormat = format,
                selectionError = "",
            )
        }
        refreshAlreadyDownloaded()
        refreshBlockedReason()
    }

    private fun persistSelection() {
        val s = _state.value
        viewModelScope.launch { preferences.setLastFormat(s.selectedCodec, s.selectedResolution) }
    }

    private fun applyInspection(result: InspectionResult) {
        _state.update { s ->
            val best =
                rememberedSelection(result)
                    ?: result.formats.firstOrNull { it.isBest }
                    ?: result.formats.first()
            val track =
                if (subtitlesEnabledPref || s.subtitlesEnabled) {
                    preselectedTrack(result, defaultSubtitleMode)
                } else {
                    null
                }
            s.copy(
                isInspecting = false,
                inspection = result,
                infoError = "",
                selectedCodec = best.codec,
                selectedResolution = best.height,
                selectedFormat = best,
                selectionError = "",
                selectedTrackId = track?.selectionId ?: "",
                selectedTrack = track,
                failure = shownFailure(lastTerminalJob, result.videoId, s.url),
                statusMessage =
                    "Inspected \"${result.title}\" — " +
                        "${result.codecs.size} codec(s), ${result.resolutions.size} resolution(s), " +
                        "${result.subtitleTracks.size} subtitle track(s).",
                statusState = Tokens.StatusMarkState.OK,
            )
        }
        refreshAlreadyDownloaded()
        refreshBlockedReason()
    }

    /** Settings changed the default mode after inspection: re-preselect. */
    fun onDefaultSubtitleModeChanged(mode: DefaultSubtitleMode) {
        defaultSubtitleMode = mode
        _state.value.inspection?.let { info ->
            val track = preselectedTrack(info, mode)
            _state.update {
                it.copy(selectedTrackId = track?.selectionId ?: "", selectedTrack = track)
            }
        }
        refreshBlockedReason()
    }

    // ------------------------------------------------- format (one state store)

    /** Codec dropdown writes the shared selection and re-derives resolution. */
    fun onCodecSelected(codec: String) {
        _state.update { s ->
            val heights = s.inspection?.resolutionsFor(codec).orEmpty()
            val height = if (heights.contains(s.selectedResolution)) s.selectedResolution else RESOLUTION_BEST
            val format = s.inspection?.resolveFormat(codec, height)
            s.copy(
                selectedCodec = codec,
                selectedResolution = format?.height ?: height,
                selectedFormat = format,
                selectionError =
                    if (s.inspection != null && format == null) {
                        "This codec has no stream at that resolution."
                    } else {
                        ""
                    },
            )
        }
        persistSelection()
        refreshAlreadyDownloaded()
        refreshBlockedReason()
    }

    /** Resolution dropdown writes the SAME selection as the codec dropdown. */
    fun onResolutionSelected(height: Int) {
        _state.update { s ->
            val currentCodecFormat = s.inspection?.resolveFormat(s.selectedCodec, height)
            val format = currentCodecFormat ?: s.inspection?.formats?.firstOrNull { option ->
                height == RESOLUTION_BEST || option.height == height
            }
            s.copy(
                selectedCodec = format?.codec ?: s.selectedCodec,
                selectedResolution = format?.height ?: height,
                selectedFormat = format,
                selectionError =
                    if (s.inspection != null && format == null) {
                        "This codec has no stream at that resolution."
                    } else {
                        ""
                    },
            )
        }
        persistSelection()
        refreshAlreadyDownloaded()
        refreshBlockedReason()
    }

    /** Table row click writes the SAME three fields as the two dropdowns. */
    fun onFormatSelected(format: FormatOption) {
        _state.update {
            it.copy(
                selectedCodec = format.codec,
                selectedResolution = format.height,
                selectedFormat = format,
                selectionError = "",
            )
        }
        persistSelection()
        refreshAlreadyDownloaded()
        refreshBlockedReason()
    }

    private fun InspectionResult.resolutionsFor(codec: String): List<Int> {
        if (codec == CODEC_BEST) return listOf(RESOLUTION_BEST)
        return formats.filter { it.codec.equals(codec, ignoreCase = true) }
            .map { it.height }
            .distinct()
            .sortedDescending()
            .plus(RESOLUTION_BEST)
            .distinct()
    }

    private fun InspectionResult.resolveFormat(
        codec: String,
        height: Int,
    ): FormatOption? =
        if (codec == CODEC_BEST) {
            if (height == RESOLUTION_BEST) {
                formats.firstOrNull { it.isBest } ?: formats.firstOrNull()
            } else {
                // "Best codec" at an explicit height means the largest stream
                // served at that height (any codec), never the Best row:
                // snapping back to Best here made the quality chips look dead
                // and would have downloaded the top format instead.
                formats.filter { it.height == height }
                    .maxByOrNull { it.sizeBytes ?: 0L }
            }
        } else {
            formats.firstOrNull {
                it.codec.equals(codec, ignoreCase = true) &&
                    (height == RESOLUTION_BEST || it.height == height)
            }
        }

    private val FormatOption.isBest: Boolean
        get() = codec == CODEC_BEST || key == KEY_BEST

    // ----------------------------------------------------------- subtitle

    /**
     * One track per [DefaultSubtitleMode], resolved from code AND kind so an
     * auto track never silently becomes the manual one for the same language.
     * Mirrors the engine's default-track derivation and the desktop settings:
     * MANUAL/ORIGINAL prefer the manual track, AUTO takes the first generated
     * track, NONE leaves the video with no subtitle leg.
     */
    private fun preselectedTrack(
        info: InspectionResult,
        mode: DefaultSubtitleMode,
    ): SubtitleTrack? =
        when (mode) {
            DefaultSubtitleMode.NONE -> null
            DefaultSubtitleMode.ORIGINAL ->
                info.subtitleTracks.firstOrNull { it.isOriginal && it.kind == SubtitleKind.MANUAL }
                    ?: info.subtitleTracks.firstOrNull { it.isOriginal }
            DefaultSubtitleMode.MANUAL ->
                info.subtitleTracks.firstOrNull { it.kind == SubtitleKind.MANUAL }
            DefaultSubtitleMode.AUTO ->
                info.subtitleTracks.firstOrNull { it.kind == SubtitleKind.AUTO }
        }

    /**
     * Select by the composite `code|kind`. An unknown id is rejected rather
     * than resolved to the first track with a matching code — the desktop bug
     * this port fixes.
     */
    fun onTrackSelected(selectionId: String) {
        if (!_state.value.subtitlesEnabled) {
            _state.update { it.copy(selectedTrackId = "", selectedTrack = null, selectionError = "") }
            refreshAlreadyDownloaded()
            refreshBlockedReason()
            return
        }
        _state.update { s ->
            if (selectionId.isBlank()) {
                s.copy(selectedTrackId = "", selectedTrack = null, selectionError = "")
            } else {
                val track =
                    s.inspection?.subtitleTracks
                        ?.firstOrNull { it.selectionId == selectionId }
                if (track == null) {
                    s.copy(selectionError = "Unknown subtitle track.")
                } else {
                    s.copy(selectedTrackId = selectionId, selectedTrack = track, selectionError = "")
                }
            }
        }
        refreshAlreadyDownloaded()
        refreshBlockedReason()
    }

    // --------------------------------------------------------------- folder

    /** Publish a locally cached thumbnail path (never a remote URL) into the one state. */
    fun onCachedThumbnail(path: String) {
        val localPath = path.removePrefix("file://").removePrefix("file:")
        if (localPath.isBlank() || DownloadFormatting.isRemoteThumbnail(localPath)) return
        _state.update { it.copy(cachedThumbnailPath = localPath) }
    }

    /** Host supplies a SAF tree URI from `ActivityResultContracts.OpenDocumentTree`. */
    fun onFolderPicked(uri: String) {
        if (uri.isBlank()) return
        _state.update { it.copy(saveTreeUri = uri) }
        viewModelScope.launch { preferences.setDownloadTreeUri(uri) }
        refreshBlockedReason()
    }

    // -------------------------------------------------------- primary action

    /**
     * Desktop `primaryAction`: a running job means "queue", idle queued work
     * means "start", an already-saved form means "completed", else "download".
     */
    fun primaryAction(): DownloadPrimaryAction {
        val s = _state.value
        val running = s.isDownloading && s.activeJobId != null
        return when {
            running && (s.isActiveJobShown || s.inspection == null) -> DownloadPrimaryAction.DOWNLOADING
            running -> DownloadPrimaryAction.QUEUE
            s.pendingCount > 0 && !s.isDownloading -> DownloadPrimaryAction.START
            isCompleted(s) -> DownloadPrimaryAction.COMPLETED
            else -> DownloadPrimaryAction.DOWNLOAD
        }
    }

    /** Enabled state of the pinned primary button, derived per action mode. */
    fun canRunPrimaryAction(): Boolean =
        when (primaryAction()) {
            DownloadPrimaryAction.COMPLETED, DownloadPrimaryAction.DOWNLOADING -> false
            DownloadPrimaryAction.START -> true
            DownloadPrimaryAction.QUEUE, DownloadPrimaryAction.DOWNLOAD ->
                _state.value.let { s ->
                    !s.isInspecting && s.url.isNotBlank() && s.inspection != null &&
                        s.selectedFormat != null && s.selectionError.isEmpty() &&
                        s.blockedReason.isEmpty() && s.failure?.active != true
                }
        }

    /** Dispatch by mode so the composable never re-derives button meaning. */
    fun runPrimaryAction() {
        when (primaryAction()) {
            DownloadPrimaryAction.DOWNLOADING -> setStatus("Download in progress…")
            DownloadPrimaryAction.COMPLETED ->
                setStatus(
                    "Already downloaded at this format — pick another to fetch it again.",
                )
            DownloadPrimaryAction.START -> {
                controller.startQueue()
                setStatus("Starting queued downloads…", Tokens.StatusMarkState.OK)
            }
            DownloadPrimaryAction.QUEUE, DownloadPrimaryAction.DOWNLOAD -> enqueue(video = true)
        }
    }

    /** Subtitle card action: run the subtitle leg alone. */
    fun fetchSubtitleOnly() = enqueue(video = false)

    private fun enqueue(video: Boolean) {
        val s = _state.value
        if (video && isCompleted(s)) {
            setStatus("Already downloaded — open it from your Library.", Tokens.StatusMarkState.OK)
            return
        }
        if (s.isInspecting) return
        val info = s.inspection ?: return
        if (video && s.selectedFormat == null) {
            _state.update {
                it.copy(selectionError = "This video is not available in the selected format.")
            }
            refreshBlockedReason()
            return
        }
        val track = if (s.subtitlesEnabled) s.selectedTrack else null
        if (!video && track == null) {
            setStatus("Select a subtitle track first.")
            return
        }
        val format = s.selectedFormat
        val job =
            DownloadJobEntity(
                url = s.url,
                videoId = info.videoId,
                title = info.title,
                thumbnailUrl = info.thumbnail,
                durationSec = info.duration.toLong(),
                kind = if (video) KIND_VIDEO else KIND_SUBTITLE,
                codec = s.selectedCodec,
                resolution = s.selectedResolution.toString(),
                formatSelector = if (video) format?.key.orEmpty() else "",
                formatLabel = if (video) format?.label.orEmpty() else "",
                expectJson = "",
                outBaseName = FilenameTemplate.renderBase(filenameTemplate, info.title, info.videoId),
                saveTreeUri = s.saveTreeUri,
                subtitleLang = track?.code.orEmpty(),
                subtitleKind = track?.kind?.wireValue.orEmpty(),
                subtitleLabel = track?.label.orEmpty(),
                subtitleLegWanted = track != null,
                state = DownloadJobEntity.STATE_QUEUED,
                createdAt = System.currentTimeMillis(),
            )
        viewModelScope.launch {
            val id = controller.enqueue(job)
            // One tap downloads: start draining immediately instead of
            // requiring a second "Start queue" tap.
            controller.startQueue()
            _state.update {
                it.copy(
                    activeJobId = id,
                    statusMessage = if (video) "Queued download." else "Queued subtitle download.",
                    statusState = Tokens.StatusMarkState.OK,
                )
            }
        }
    }

    // Filename rendering lives in D's util/FilenameTemplate (the desktop parity
    // renderer). The ViewModel only supplies the committed title and video id.

    fun cancel() {
        val id = _state.value.activeJobId
        viewModelScope.launch {
            if (id != null) controller.cancel(id)
            _state.update {
                it.copy(
                    statusMessage = "Download cancelled.",
                    statusState = Tokens.StatusMarkState.TODO,
                )
            }
        }
    }

    /** True when the last finished job matches exactly the current form. */
    private fun isCompleted(s: DownloadUiState): Boolean {
        val job = lastTerminalJob ?: return false
        return job.state == DownloadJobEntity.STATE_DONE &&
            job.kind == KIND_VIDEO &&
            job.videoOutcome == LegOutcome.OK.wireValue &&
            job.videoId == (s.inspection?.videoId ?: "") &&
            job.codec == s.selectedCodec &&
            job.resolution == s.selectedResolution.toString() &&
            job.subtitleLang == (if (s.subtitlesEnabled) s.selectedTrack?.code.orEmpty() else "") &&
            job.saveTreeUri == s.saveTreeUri &&
            (!job.subtitleLegWanted || job.subtitleOutcome == LegOutcome.OK.wireValue)
    }

    private fun refreshAlreadyDownloaded() {
        _state.update { s ->
            val completed = isCompleted(s)
            val uri =
                if (completed) {
                    lastTerminalJob?.savedVideoUri?.takeIf { it.isNotBlank() } ?: s.savedVideoUri
                } else {
                    s.savedVideoUri
                }
            if (s.alreadyDownloaded == completed && s.savedVideoUri == uri) {
                s
            } else {
                s.copy(alreadyDownloaded = completed, savedVideoUri = uri)
            }
        }
    }

    // --------------------------------------------------------- job observation

    private fun applyJobs(list: List<DownloadJobEntity>) {
        val running = list.firstOrNull { it.state == DownloadJobEntity.STATE_RUNNING }
        lastTerminalJob = list.filter { it.isTerminal }.maxByOrNull { it.createdAt }
        val shown = running ?: lastTerminalJob
        _state.update { s ->
            val stage = if (running != null) running.stage else ""
            val indeterminate =
                running != null &&
                    (stage == DownloadJobEntity.STAGE_PREPARING || stage == DownloadJobEntity.STAGE_MERGING)
            composeStatusInto(
                s.copy(
                    isDownloading = running != null,
                    activeJobId = running?.id,
                    activeVideoId = running?.videoId.orEmpty(),
                    stage = stage,
                    percent =
                        when {
                            running != null -> running.progress.coerceIn(0, 99)
                            lastTerminalJob != null -> 100
                            else -> 0
                        },
                    indeterminate = indeterminate,
                    videoOutcome = shown?.videoOutcome.orEmpty(),
                    subtitleOutcome = shown?.subtitleOutcome.orEmpty(),
                    savedVideoUri = shown?.savedVideoUri.orEmpty(),
                    savedSubtitleUri = shown?.savedSubtitleUri.orEmpty(),
                    notice = shown?.notice.orEmpty(),
                    error = shown?.error.orEmpty(),
                    failure = shownFailure(shown, s.inspection?.videoId, s.url),
                    statusState = statusStateFor(shown, running != null, s.pendingCount),
                ),
            )
        }
        refreshAlreadyDownloaded()
        refreshBlockedReason()
    }

    private fun statusStateFor(
        job: DownloadJobEntity?,
        running: Boolean,
        pendingCount: Int = 0,
    ): Tokens.StatusMarkState =
        when {
            running -> Tokens.StatusMarkState.OK
            job == null -> if (pendingCount > 0) Tokens.StatusMarkState.OK else Tokens.StatusMarkState.UNCHECKED
            job.state == DownloadJobEntity.STATE_DONE -> Tokens.StatusMarkState.OK
            job.state == DownloadJobEntity.STATE_FAILED -> Tokens.StatusMarkState.ERROR
            job.state == DownloadJobEntity.STATE_CANCELLED -> Tokens.StatusMarkState.TODO
            else -> Tokens.StatusMarkState.OK
        }

    /**
     * The failure banner belongs to the video on screen: a terminal job for a
     * different video must not block Download here. It still shows on the
     * idle form (nothing typed/inspected) so the last outcome stays visible.
     */
    private fun shownFailure(
        job: DownloadJobEntity?,
        inspectionVideoId: String?,
        url: String,
    ): FailureBannerUi? {
        if (job == null) return null
        val matchesInspection =
            !inspectionVideoId.isNullOrBlank() && job.videoId == inspectionVideoId
        val idleForm = inspectionVideoId == null && url.isBlank()
        val scoped = job.state == DownloadJobEntity.STATE_RUNNING || matchesInspection || idleForm
        return if (scoped) failureFrom(job.error) else null
    }

    private fun failureFrom(error: String): FailureBannerUi? {
        if (error.isBlank()) return null
        val code =
            when {
                error.contains("age", true) || error.contains("login", true) -> FailureCode.restricted
                error.contains("private", true) || error.contains("removed", true) -> FailureCode.unavailable
                error.contains("429", true) || error.contains("bot", true) -> FailureCode.throttled
                error.contains("network", true) || error.contains("offline", true) -> FailureCode.network
                error.contains("format", true) -> FailureCode.format
                else -> FailureCode.other
            }
        return FailureBannerUi(
            code = code,
            title = "Download failed",
            detail = error.lineSequence().first { it.isNotBlank() },
            remediation = remediation(code),
            active = true,
        )
    }

    private fun remediation(code: FailureCode): String =
        when (code) {
            FailureCode.restricted -> "Sign in to the video host, then inspect this URL again."
            FailureCode.unavailable -> "This video is no longer available. Try another URL."
            FailureCode.throttled -> "Wait a moment and retry the failed leg."
            FailureCode.network -> "Check your connection and retry the failed leg."
            FailureCode.format -> "Pick another format for this video."
            FailureCode.other -> "Retry the failed leg, or pick a different format."
        }

    @Suppress("CyclomaticComplexMethod")
    private fun composeStatusInto(s: DownloadUiState): DownloadUiState {
        val trackCode = s.selectedTrack?.code
        val base =
            when {
                s.isDownloading -> "${DownloadFormatting.stageLabel(s.stage, s.indeterminate)} ${s.percent}%"
                s.videoOutcome == LegOutcome.OK.wireValue &&
                    s.subtitleOutcome == LegOutcome.OK.wireValue ->
                    "Saved video and subtitle${if (trackCode == null) "" else " ($trackCode)"}."
                s.videoOutcome == LegOutcome.OK.wireValue -> "Saved video."
                s.subtitleOutcome == LegOutcome.OK.wireValue ->
                    "Saved subtitle${if (trackCode == null) "" else " ($trackCode)"}."
                s.videoOutcome == LegOutcome.FAILED.wireValue ||
                    s.subtitleOutcome == LegOutcome.FAILED.wireValue ->
                    "Download failed. ${s.error}"
                s.videoOutcome == LegOutcome.CANCELLED.wireValue ||
                    s.subtitleOutcome == LegOutcome.CANCELLED.wireValue -> "Download cancelled."
                else -> s.statusMessage
            }
        val cleanBase =
            if (queueNote.isEmpty()) {
                base
            } else {
                generateSequence(base) { it.removeSuffix(" $queueNote").takeIf { cleaned -> cleaned != it } }
                    .last()
            }
        val message = listOf(cleanBase, queueNote).filter { it.isNotBlank() }.joinToString(" ")
        return if (s.statusMessage == message) s else s.copy(statusMessage = message)
    }

    /** First actionable reason shown beside a disabled primary button. */
    private fun refreshBlockedReason() {
        _state.update { s ->
            val reason =
                when {
                    s.failure?.active == true -> s.failure!!.remediation
                    s.infoError.isNotBlank() -> s.infoError
                    s.selectionError.isNotBlank() -> s.selectionError
                    s.saveTreeUri.isBlank() -> "Choose a download folder before downloading."
                    s.inspection != null && s.selectedFormat == null ->
                        "This video is not available in the selected format."
                    s.url.isBlank() -> "Paste a video URL first."
                    else -> ""
                }
            val already = isCompleted(s)
            if (s.blockedReason == reason && s.alreadyDownloaded == already) {
                s
            } else {
                s.copy(blockedReason = reason, alreadyDownloaded = already)
            }
        }
    }

    private fun setStatus(
        message: String,
        state: Tokens.StatusMarkState = Tokens.StatusMarkState.TODO,
    ) = _state.update { it.copy(statusMessage = message, statusState = state) }

    companion object {
        /** Desktop's committed-change debounce. */
        const val INSPECTION_DEBOUNCE_MS = 600L
        const val CODEC_BEST = "best"
        const val RESOLUTION_BEST = 0
        const val KEY_BEST = "best"
        const val KIND_VIDEO = "video"
        const val KIND_SUBTITLE = "subtitle"

        /** Alias for D's renderer default; kept for authored tests/previews. */
        const val DEFAULT_FILENAME_TEMPLATE = FilenameTemplate.DEFAULT
    }
}
