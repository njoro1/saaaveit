package io.saaaveit.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.saaaveit.app.data.repository.PreferencesRepository
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import io.saaaveit.app.domain.model.DefaultSubtitleMode
import io.saaaveit.app.navigation.EnvironmentRowUi
import io.saaaveit.app.navigation.ReadinessRowUi
import io.saaaveit.app.navigation.SettingsUiState
import io.saaaveit.app.ui.download.DownloadFormatting
import io.saaaveit.app.ui.theme.Tokens
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Single state for Settings. Every setter autosaves through [PreferencesRepository]
 * (DataStore); there is deliberately no Save button and no dirty flag on mobile.
 * Desktop-only shortcut rows and the quick-actions sheet are not surfaced (plan Â§8.4).
 */
@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val preferencesRepository: PreferencesRepository,
        private val system: SettingsSystem,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(SettingsUiState())
        val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

        init {
            observePreference(preferencesRepository.theme) { copy(theme = it) }
            observePreference(preferencesRepository.accent) { copy(accent = it) }
            observePreference(preferencesRepository.comfortable) { copy(comfortable = it) }
            observePreference(preferencesRepository.reducedMotion) { copy(reducedMotion = it) }
            // Folder changes (possibly made on the Download screen) must
            // refresh diagnostics immediately, not only on View log.
            viewModelScope.launch {
                preferencesRepository.downloadTreeUri.collect { uri ->
                    _uiState.update { it.copy(downloadTreeUri = uri) }
                    refreshDiagnostics()
                }
            }
            observePreference(preferencesRepository.filenameTemplate) { copy(filenameTemplate = it) }
            observePreference(preferencesRepository.defaultSubtitleMode) { copy(defaultSubtitleMode = it) }
            observePreference(preferencesRepository.subtitlesEnabled) { copy(subtitlesEnabled = it) }
            refreshDiagnostics()
        }

        private fun <T> observePreference(
            flow: kotlinx.coroutines.flow.Flow<T>,
            bind: SettingsUiState.(T) -> SettingsUiState,
        ) {
            viewModelScope.launch {
                flow.collect { value -> _uiState.update { it.bind(value) } }
            }
        }

        // ------------------------------------------------------------- appearance

        fun setTheme(theme: AppTheme) {
            _uiState.update { it.copy(theme = theme) }
            viewModelScope.launch { preferencesRepository.setTheme(theme) }
        }

        fun setAccent(accent: AccentName) {
            _uiState.update { it.copy(accent = accent) }
            viewModelScope.launch { preferencesRepository.setAccent(accent) }
        }

        fun setComfortable(enabled: Boolean) {
            _uiState.update { it.copy(comfortable = enabled) }
            viewModelScope.launch { preferencesRepository.setComfortable(enabled) }
        }

        fun setReducedMotion(enabled: Boolean) {
            _uiState.update { it.copy(reducedMotion = enabled) }
            viewModelScope.launch { preferencesRepository.setReducedMotion(enabled) }
        }

        // -------------------------------------------------------------- downloads

        /** SAF tree picker result; persistable permission is taken before saving. */
        fun onFolderPicked(uriString: String) {
            if (!system.persistFolderPermission(uriString)) {
                setStatus("Could not keep that folder.")
                return
            }
            _uiState.update { it.copy(downloadTreeUri = uriString) }
            viewModelScope.launch { preferencesRepository.setDownloadTreeUri(uriString) }
            refreshDiagnostics()
        }

        fun setFilenameTemplate(template: String) {
            val value = template.ifBlank { DEFAULT_TEMPLATE }
            _uiState.update { it.copy(filenameTemplate = value) }
            viewModelScope.launch { preferencesRepository.setFilenameTemplate(value) }
        }

        fun setSubtitlesEnabled(enabled: Boolean) {
            _uiState.update { it.copy(subtitlesEnabled = enabled) }
            viewModelScope.launch { preferencesRepository.setSubtitlesEnabled(enabled) }
        }

        fun setDefaultSubtitleMode(mode: DefaultSubtitleMode) {
            _uiState.update { it.copy(defaultSubtitleMode = mode) }
            viewModelScope.launch { preferencesRepository.setDefaultSubtitleMode(mode) }
        }

        // ------------------------------------------------------------- diagnostics

        fun refreshDiagnostics() {
            val probe = system.probe()
            val folderUri = _uiState.value.downloadTreeUri
            val folderState =
                if (folderUri.isBlank()) {
                    if (probe.folder == Tokens.StatusMarkState.OK) Tokens.StatusMarkState.TODO else probe.folder
                } else {
                    Tokens.StatusMarkState.OK
                }
            val version = system.engineVersion()
            val rows =
                listOf(
                    ReadinessRowUi(
                        id = "extractor",
                        label = "Extractor",
                        state = probe.extractor,
                        detail = if (probe.extractor == Tokens.StatusMarkState.OK) "Available ($version)" else "Not found",
                        hint = "",
                        actionable =
                            probe.extractor != Tokens.StatusMarkState.NA &&
                                probe.extractor != Tokens.StatusMarkState.UNCHECKED,
                    ),
                    ReadinessRowUi(
                        id = "ffmpeg",
                        label = "ffmpeg",
                        state = probe.ffmpeg,
                        detail = if (probe.ffmpeg == Tokens.StatusMarkState.OK) "Bundled ffmpeg available" else "Not found",
                        hint = "",
                        actionable =
                            probe.ffmpeg != Tokens.StatusMarkState.NA &&
                                probe.ffmpeg != Tokens.StatusMarkState.UNCHECKED,
                    ),
                    ReadinessRowUi(
                        id = "output",
                        label = "Download folder",
                        state = folderState,
                        detail =
                            if (folderUri.isBlank()) {
                                "Not chosen"
                            } else {
                                DownloadFormatting.folderDisplayName(folderUri)
                            },
                        hint = "",
                        actionable = true,
                    ),
                )
            val environment =
                listOf(
                    EnvironmentRowUi("App folder", system.appFolder()),
                    EnvironmentRowUi("Settings store", system.settingsStorePath()),
                    EnvironmentRowUi("Log file", system.logPath()),
                    EnvironmentRowUi("Engine version", version.ifBlank { "Not available" }),
                )
            val (errors, warnings) = system.logCounts()
            _uiState.update { current ->
                current.copy(
                    readiness = rows,
                    environment = environment,
                    engineVersion = version,
                    logText = system.readLog(),
                    logErrorCount = errors,
                    logWarnCount = warnings,
                    logPath = system.logPath(),
                    appFolder = system.appFolder(),
                    settingsStorePath = system.settingsStorePath(),
                )
            }
        }

        fun openDownloadFolder() {
            val uri = _uiState.value.downloadTreeUri
            if (!system.openDownloadFolder(uri)) {
                setStatus(if (uri.isBlank()) "No download folder chosen yet." else "Couldn't open that folder.")
            }
        }

        fun exportLog() {
            val state = _uiState.value
            val exported = system.exportLog(state.logText, "saaaveit.log")
            setStatus(if (exported) "Log exported." else "Couldn't export the log.")
        }

        // ------------------------------------------------------------ danger zone

        fun onResetConfirmationChange(value: String) {
            _uiState.update { it.copy(resetConfirmation = value) }
        }

        /** Enter in the field fires only when the exact word is present. */
        fun submitResetConfirmation() {
            if (_uiState.value.canClearSettings) clearStoredSettings()
        }

        fun clearStoredSettings() {
            if (!_uiState.value.canClearSettings) return
            viewModelScope.launch {
                preferencesRepository.clearAll()
                _uiState.update { SettingsUiState(statusMessage = "Stored settings cleared.") }
                refreshDiagnostics()
            }
        }

        fun dismissStatus() {
            if (_uiState.value.statusMessage.isNotEmpty()) setStatus("")
        }

        private fun setStatus(message: String) {
            _uiState.update { it.copy(statusMessage = message) }
        }

        companion object {
            const val DEFAULT_TEMPLATE = "%(title)s [%(id)s]"
        }
    }
