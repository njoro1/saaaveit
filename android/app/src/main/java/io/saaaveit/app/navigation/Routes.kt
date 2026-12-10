package io.saaaveit.app.navigation

import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import io.saaaveit.app.domain.model.DefaultSubtitleMode
import io.saaaveit.app.domain.model.FailureCode
import io.saaaveit.app.domain.model.FormatOption
import io.saaaveit.app.domain.model.InspectionResult
import io.saaaveit.app.domain.model.SubtitleTrack
import io.saaaveit.app.ui.theme.Tokens

/**
 * Navigation and ViewModel state shapes for the three destinations.
 *
 * No Quick actions destination exists in v1 (decision table). Each screen has
 * exactly one `StateFlow<UiState>`; the shapes below are the frozen contract
 * workstreams E (Download) and F (Library + Settings) build against. Strings
 * hold the persisted wire values from `domain.model`, not UI-local enums.
 */
object Routes {
    const val DOWNLOAD = "download"
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
    const val START = DOWNLOAD
    val ALL: List<String> = listOf(DOWNLOAD, LIBRARY, SETTINGS)
}

/** Navigation Compose destinations. Routes are kept alive, not recreated. */
sealed class Route(val route: String) {
    object Download : Route(Routes.DOWNLOAD)

    object Library : Route(Routes.LIBRARY)

    object Settings : Route(Routes.SETTINGS)
}

/**
 * What the pinned Download action button means right now (desktop
 * `primaryAction`). Shared so the ViewModel, the screen and tests all derive the
 * same label from the same vocabulary.
 *
 * [QUEUE] is the "Add to queue" mode while a job is running: new picks are
 * appended to the serial lane instead of starting a second worker.
 */
enum class DownloadPrimaryAction {
    /** Nothing in flight: queue the current picks and start at once. */
    DOWNLOAD,

    /** A job is running: joining the batch is the primary action. */
    QUEUE,

    /** The running job is the video on screen: no primary action, just Cancel. */
    DOWNLOADING,

    /** Work is waiting but idle (restored queue): start draining it. */
    START,

    /** The video on screen is already saved at exactly the current picks. */
    COMPLETED,
    ;

    val label: String
        get() =
            when (this) {
                DOWNLOAD -> "Download"
                QUEUE -> "Add to queue"
                DOWNLOADING -> "Downloading…"
                START -> "Start queue"
                COMPLETED -> "Completed"
            }
}

/** Structured failure banner (v1); `code` drives the remediation copy. */
data class FailureBannerUi(
    val code: FailureCode,
    val title: String,
    val detail: String,
    val remediation: String,
    val active: Boolean,
)

/**
 * Single state for DownloadViewModel (desktop `DownloaderBridge` semantics).
 *
 * Format dropdowns, the format table and the committed job read ONE selection
 * (`selectedCodec` + `selectedResolution` + `selectedFormat`), preserving the
 * desktop `BoundComboBox` invariant. Subtitle selection is the composite
 * [selectedTrackId] (`code|kind`), never a bare language code.
 *
 * `stage` uses the `DownloadJobEntity.STAGE_*` values. Progress is capped at 99
 * while busy; [indeterminate] selects the preparing/merging sweep instead of a
 * number. `statusState` carries the desktop five-state status footer.
 */
data class DownloadUiState(
    val url: String = "",
    val isInspecting: Boolean = false,
    val inspection: InspectionResult? = null,
    val infoError: String = "",
    val selectedCodec: String = "best",
    /** 0 means "Best". */
    val selectedResolution: Int = 0,
    val selectedFormat: FormatOption? = null,
    val selectionError: String = "",
    /** `code|kind`; empty means "None — video only". */
    val selectedTrackId: String = "",
    val selectedTrack: SubtitleTrack? = null,
    /** True when the current picks exactly match a completed download. */
    val alreadyDownloaded: Boolean = false,
    /** Subtitle download master switch (Settings); subtitle UI hides when off. */
    val subtitlesEnabled: Boolean = false,
    val saveTreeUri: String = "",
    val isDownloading: Boolean = false,
    /** Waiting jobs; lets the primary button say "Add to queue" while busy. */
    val pendingCount: Int = 0,
    /** Locally cached thumbnail from D's ThumbnailCache; never a remote URL. */
    val cachedThumbnailPath: String = "",
    val activeJobId: Long? = null,
    /** Video id of the running job; empty when idle. */
    val activeVideoId: String = "",
    val stage: String = "",
    val percent: Int = 0,
    val indeterminate: Boolean = false,
    val videoOutcome: String = "",
    val subtitleOutcome: String = "",
    val savedVideoUri: String = "",
    val savedSubtitleUri: String = "",
    val notice: String = "",
    val error: String = "",
    val statusMessage: String = "",
    val statusState: Tokens.StatusMarkState = Tokens.StatusMarkState.OK,
    /** First actionable readiness hint shown beside a disabled primary button. */
    val blockedReason: String = "",
    val failure: FailureBannerUi? = null,
) {
    /** Pure derivation from the fields above; the ViewModel does not store it. */
    val canDownload: Boolean
        get() =
            !isInspecting && !isDownloading && url.isNotBlank() &&
                inspection != null && selectedFormat != null &&
                blockedReason.isEmpty() && failure?.active != true

    val canInspect: Boolean
        get() = !isInspecting && !isDownloading && url.isNotBlank()

    val canCancel: Boolean get() = isDownloading

    /** True when the running job is the video currently on screen. */
    val isActiveJobShown: Boolean
        get() = isDownloading && activeVideoId.isNotBlank() && activeVideoId == inspection?.videoId
}

/** One history row as rendered by the Library (inventory §10). */
data class HistoryRowUi(
    val index: Int,
    val uri: String,
    val name: String,
    val folder: String,
    val kind: String,
    val kindLabel: String,
    val detail: String,
    val sizeText: String,
    val whenText: String,
    /** False -> dimmed row, "missing from disk" tag and disabled Open. */
    val exists: Boolean,
    /** Locally cached thumbnail file URL or path; never a remote URL. */
    val thumbnailPath: String,
    val durationSec: Long,
    val selected: Boolean,
    /** Saved page URL, used by RedownloadHistoryEntry. */
    val sourceUrl: String = "",
    /** Video id used to find the cached thumbnail. */
    val videoId: String = "",
)

/** One queued/running/failed job as rendered above Library history. */
data class LibraryActiveJobUi(
    val id: Long,
    val title: String,
    val stateLabel: String,
    val percent: Int,
    val url: String,
    val kind: String,
    val failed: Boolean,
)

/** Single state for LibraryViewModel. */
data class LibraryUiState(
    val rows: List<HistoryRowUi> = emptyList(),
    val activeJobs: List<LibraryActiveJobUi> = emptyList(),
    val selectedUri: String = "",
    val isClearDialogOpen: Boolean = false,
    val saveTreeUri: String = "",
    val isLoading: Boolean = false,
    val statusMessage: String = "",
    /** Structured failure banner; replaces F's second StateFlow at W3. */
    val failure: FailureBannerUi? = null,
) {
    val fileCount: Int get() = rows.size
    val canClear: Boolean get() = rows.isNotEmpty()
}

/** Readiness/diagnostics row; `state` is the same five-state StatusMark vocabulary. */
data class ReadinessRowUi(
    val id: String,
    val label: String,
    val state: Tokens.StatusMarkState,
    val detail: String,
    val hint: String,
    val actionable: Boolean,
)

data class EnvironmentRowUi(
    val label: String,
    val value: String,
)

/** Single state for SettingsViewModel. Everything autosaves; there is no Save button. */
data class SettingsUiState(
    val theme: AppTheme = AppTheme.DARK,
    /** Cobalt is the brand default, matching Theme.qml (six picker accents). */
    val accent: AccentName = AccentName.COBALT,
    val comfortable: Boolean = false,
    val reducedMotion: Boolean = false,
    val downloadTreeUri: String = "",
    val filenameTemplate: String = "%(title)s [%(id)s]",
    val defaultSubtitleMode: DefaultSubtitleMode = DefaultSubtitleMode.NONE,
    /** Master switch for subtitle download UI/logic; off by default. */
    val subtitlesEnabled: Boolean = false,
    val readiness: List<ReadinessRowUi> = emptyList(),
    val environment: List<EnvironmentRowUi> = emptyList(),
    val engineVersion: String = "",
    val logText: String = "",
    val logErrorCount: Int = 0,
    val logWarnCount: Int = 0,
    val logPath: String = "",
    val appFolder: String = "",
    val settingsStorePath: String = "",
    /** Danger zone arms only when this equals `RESET`. */
    val resetConfirmation: String = "",
    val statusMessage: String = "",
) {
    val canClearSettings: Boolean get() = resetConfirmation == "RESET"

    val readinessScore: String
        get() {
            val actionable = readiness.count { it.actionable }
            val ready = readiness.count { it.state == Tokens.StatusMarkState.OK }
            val missing = actionable - ready
            return if (missing <= 0) "All ready" else "$missing to sort out"
        }
}
