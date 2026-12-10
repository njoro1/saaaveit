package io.saaaveit.app.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.db.HistoryEntity
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.data.repository.HistoryRepository
import io.saaaveit.app.data.repository.PreferencesRepository
import io.saaaveit.app.domain.model.FailureCode
import io.saaaveit.app.domain.model.JobKind
import io.saaaveit.app.navigation.FailureBannerUi
import io.saaaveit.app.navigation.HistoryRowUi
import io.saaaveit.app.navigation.LibraryActiveJobUi
import io.saaaveit.app.navigation.LibraryUiState
import io.saaaveit.app.ui.download.DownloadJobController
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

/**
 * Single state for the Library: [uiState] is the frozen `LibraryUiState`.
 *
 * The structured failure banner and the source URL / video id needed to replay
 * a history entry now live in that one state (`LibraryUiState.failure`,
 * `HistoryRowUi.sourceUrl`, `HistoryRowUi.videoId`). [failure] is kept only as a
 * read-only projection of the state for authored tests and previews; it is no
 * longer a second source of truth.
 */
@HiltViewModel
class LibraryViewModel
    @Inject
    constructor(
        private val historyRepository: HistoryRepository,
        private val preferencesRepository: PreferencesRepository,
        private val actions: LibraryActions,
        private val jobs: DownloadRepository,
        private val controller: DownloadJobController,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(LibraryUiState(isLoading = true))
        val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

        /** Read-only projection of the one state (kept for authored tests/previews). */
        val failure: StateFlow<FailureBannerUi?> =
            uiState
                .map { it.failure }
                .stateIn(viewModelScope, SharingStarted.Eagerly, null)

        private val _redownloadRequests = MutableSharedFlow<RedownloadRequest>(extraBufferCapacity = 1)
        val redownloadRequests: SharedFlow<RedownloadRequest> = _redownloadRequests.asSharedFlow()

        init {
            viewModelScope.launch {
                combine(
                    historyRepository.observeAll(),
                    preferencesRepository.downloadTreeUri,
                    jobs.observeJobs(),
                ) { entities, treeUri, jobEntities ->
                    val newestFirst = entities.sortedByDescending { it.whenEpoch }
                    val rows =
                        newestFirst.mapIndexed { index, entity ->
                            entity.toRow(
                                index = index,
                                selectedUri = _uiState.value.selectedUri,
                                folder = treeUri,
                                exists = actions.exists(entity.uri),
                                thumbnailPath = actions.thumbnail(entity.videoId, entity.url),
                            )
                        }
                    Triple(rows, treeUri, jobEntities.toActiveJobs())
                }.collect { (rows, treeUri, activeJobs) ->
                    _uiState.update { current ->
                        val stillSelected = rows.any { it.uri == current.selectedUri }
                        current.copy(
                            rows = rows,
                            activeJobs = activeJobs,
                            saveTreeUri = treeUri,
                            isLoading = false,
                            selectedUri = if (stillSelected) current.selectedUri else "",
                            isClearDialogOpen = if (rows.isEmpty()) false else current.isClearDialogOpen,
                        )
                    }
                }
            }
        }

        /** Clicking a row toggles the detail sheet; selection is one Uri, not an index. */
        fun select(uri: String) {
            _uiState.update { current ->
                current.copy(selectedUri = if (current.selectedUri == uri) "" else uri)
            }
        }

        fun dismissDetail() {
            _uiState.update { it.copy(selectedUri = "") }
        }

        fun open(row: HistoryRowUi) {
            if (!row.exists) {
                setStatus("That file is no longer on disk.")
                return
            }
            if (!actions.open(row.uri)) setStatus("Couldn't open that file.")
        }

        fun reveal(row: HistoryRowUi) {
            if (!actions.reveal(row.uri)) {
                // The document is still in the tree; opening the tree is the useful fallback.
                if (!actions.openDownloadFolder(_uiState.value.saveTreeUri)) {
                    setStatus("Couldn't reveal that file.")
                }
            }
        }

        fun copyUri(row: HistoryRowUi) {
            actions.copyUri(row.uri)
            setStatus("URI copied.")
        }

        fun openDownloadFolder() {
            val tree = _uiState.value.saveTreeUri
            if (tree.isBlank()) {
                setStatus("No download folder chosen yet. Set one in Settings.")
            } else if (!actions.openDownloadFolder(tree)) {
                setStatus("Couldn't open the download folder.")
            }
        }

        fun requestClearHistory() {
            if (_uiState.value.canClear) {
                _uiState.update { it.copy(isClearDialogOpen = true) }
            }
        }

        fun dismissClearHistory() {
            _uiState.update { it.copy(isClearDialogOpen = false) }
        }

        /** Destructive action: only reachable from the explicit confirm button. */
        fun confirmClearHistory() {
            viewModelScope.launch {
                historyRepository.clear()
                _uiState.update {
                    it.copy(
                        isClearDialogOpen = false,
                        selectedUri = "",
                        rows = emptyList(),
                        statusMessage = "Download history cleared.",
                        failure = null,
                    )
                }
            }
        }

        /**
         * v1 re-download: hand the saved source URL and kind to the Download screen.
         * A queued download is allowed — the Download screen owns serialisation.
         */
        fun redownload(row: HistoryRowUi) {
            val url = row.sourceUrl.trim()
            if (url.isEmpty()) {
                reportFailure(
                    code = FailureCode.other,
                    detail = "That entry was saved without a source URL.",
                    remediation = "Open the Download screen and paste the video URL to fetch it again.",
                )
                return
            }
            val request =
                RedownloadRequest(
                    url = url,
                    kind = row.kind,
                    detail = row.detail,
                    name = row.name,
                )
            _redownloadRequests.tryEmit(request)
            setStatus("Opening the Download screen to re-download.")
        }

        /** Rendered as the structured FailureBannerUi on this screen (plan decision 5). */
        fun reportFailure(
            code: FailureCode,
            detail: String,
            remediation: String = remediationFor(code),
        ) = reportFailure(
            FailureBannerUi(
                code = code,
                title = "Re-download failed",
                detail = detail,
                remediation = remediation,
                active = true,
            ),
        )

        /** Full overload used when a caller already has a classified banner. */
        fun reportFailure(banner: FailureBannerUi) {
            _uiState.update { it.copy(failure = banner) }
        }

        fun dismissFailure() {
            _uiState.update { it.copy(failure = null) }
        }

        fun clearStatus() {
            if (_uiState.value.statusMessage.isNotEmpty()) setStatus("")
        }

        /** Retry a failed job by replaying its source URL on Download. */
        fun retryActiveJob(job: LibraryActiveJobUi) {
            if (job.url.isBlank()) {
                setStatus("That job was saved without a source URL.")
                return
            }
            _redownloadRequests.tryEmit(
                RedownloadRequest(url = job.url, kind = job.kind, detail = "", name = job.title),
            )
            setStatus("Opening the Download screen to retry.")
        }

        fun cancelActiveJob(id: Long) {
            viewModelScope.launch { controller.cancel(id) }
        }

        private fun List<DownloadJobEntity>.toActiveJobs(): List<LibraryActiveJobUi> =
            filter { it.state in DownloadJobEntity.ACTIVE_STATES || it.state == DownloadJobEntity.STATE_FAILED }
                .sortedByDescending { it.createdAt }
                .take(MAX_ACTIVE_JOBS)
                .map { job ->
                    LibraryActiveJobUi(
                        id = job.id,
                        title = job.title.ifBlank { job.url },
                        stateLabel =
                            when (job.state) {
                                DownloadJobEntity.STATE_RUNNING ->
                                    "Downloading · ${job.progress.coerceIn(0, PERCENT_FULL - 1)}%"
                                DownloadJobEntity.STATE_FAILED -> "Failed"
                                else -> "Waiting"
                            },
                        percent = job.progress.coerceIn(0, PERCENT_FULL),
                        url = job.url,
                        kind = job.kind,
                        failed = job.state == DownloadJobEntity.STATE_FAILED,
                    )
                }

        private fun setStatus(message: String) {
            _uiState.update { it.copy(statusMessage = message) }
        }

        private companion object {
            const val MAX_ACTIVE_JOBS = 6
            const val PERCENT_FULL = 100
        }

        private fun remediationFor(code: FailureCode): String =
            when (code) {
                FailureCode.restricted -> "Sign in to the video host, then try again."
                FailureCode.unavailable -> "The video is gone or private. Pick another entry."
                FailureCode.throttled -> "Wait a moment, then retry."
                FailureCode.network -> "Check your connection, then retry."
                FailureCode.format -> "The saved format is no longer offered. Pick a new one on Download."
                FailureCode.other -> "Try again, or check the log for details."
            }

        private fun HistoryEntity.toRow(
            index: Int,
            selectedUri: String,
            folder: String,
            exists: Boolean,
            thumbnailPath: String,
        ): HistoryRowUi {
            val parsed = runCatching { URI.create(uri) }.getOrNull()
            val leaf =
                runCatching {
                    java.net.URLDecoder.decode(parsed?.path?.substringAfterLast('/').orEmpty(), "UTF-8")
                }.getOrDefault(parsed?.path?.substringAfterLast('/').orEmpty())
            val displayName = leaf.ifBlank { title }.ifBlank { uri }
            return HistoryRowUi(
                index = index,
                uri = uri,
                name = displayName,
                folder = folder,
                kind = kind,
                kindLabel = if (kind == JobKind.SUBTITLE.wireValue) "Subtitle" else "Video",
                detail = detail,
                sizeText = formatSize(sizeBytes),
                whenText = formatWhen(whenEpoch),
                exists = exists,
                thumbnailPath = thumbnailPath,
                durationSec = durationSec,
                selected = selectedUri == uri,
                sourceUrl = url,
                videoId = videoId,
            )
        }

        private fun formatSize(bytes: Long): String =
            when {
                bytes <= 0 -> "—"
                bytes < 1024 -> "$bytes B"
                bytes < 1024L * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
                bytes < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024))
                else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
            }

        private fun formatWhen(epochMillis: Long): String {
            if (epochMillis <= 0) return "—"
            val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            return format.format(Date(epochMillis))
        }
    }
