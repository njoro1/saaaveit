package io.saaaveit.app.data.repository

import io.saaaveit.app.data.prefs.DEFAULT_FILENAME_TEMPLATE
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import io.saaaveit.app.domain.model.DefaultSubtitleMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-memory settings for E/F tests and for the shared contract suite.
 *
 * Defaults mirror plan §6.3 exactly, including the six-choice accent picker
 * with cobalt as the brand default. No DataStore or Android context is used.
 */
@Suppress("TooManyFunctions")
class FakePreferencesRepository : PreferencesRepository {
    private val _downloadTreeUri = MutableStateFlow("")
    private val _filenameTemplate = MutableStateFlow(DEFAULT_FILENAME_TEMPLATE)
    private val _defaultSubtitleMode = MutableStateFlow(DefaultSubtitleMode.NONE)
    private val _theme = MutableStateFlow(AppTheme.DARK)
    private val _accent = MutableStateFlow(AccentName.COBALT)
    private val _comfortable = MutableStateFlow(false)
    private val _reducedMotion = MutableStateFlow(false)
    private val _lastFormatCodec = MutableStateFlow("")
    private val _lastFormatResolution = MutableStateFlow(0)
    private val _subtitlesEnabled = MutableStateFlow(false)

    override val downloadTreeUri: Flow<String> = _downloadTreeUri.asStateFlow()
    override val filenameTemplate: Flow<String> = _filenameTemplate.asStateFlow()
    override val defaultSubtitleMode: Flow<DefaultSubtitleMode> = _defaultSubtitleMode.asStateFlow()
    override val theme: Flow<AppTheme> = _theme.asStateFlow()
    override val accent: Flow<AccentName> = _accent.asStateFlow()
    override val comfortable: Flow<Boolean> = _comfortable.asStateFlow()
    override val reducedMotion: Flow<Boolean> = _reducedMotion.asStateFlow()
    override val lastFormatCodec: Flow<String> = _lastFormatCodec.asStateFlow()
    override val lastFormatResolution: Flow<Int> = _lastFormatResolution.asStateFlow()
    override val subtitlesEnabled: Flow<Boolean> = _subtitlesEnabled.asStateFlow()

    override suspend fun setDownloadTreeUri(uri: String) {
        _downloadTreeUri.value = uri
    }

    override suspend fun setFilenameTemplate(template: String) {
        _filenameTemplate.value = template
    }

    override suspend fun setDefaultSubtitleMode(mode: DefaultSubtitleMode) {
        _defaultSubtitleMode.value = mode
    }

    override suspend fun setTheme(theme: AppTheme) {
        _theme.value = theme
    }

    override suspend fun setAccent(accent: AccentName) {
        _accent.value = accent
    }

    override suspend fun setComfortable(enabled: Boolean) {
        _comfortable.value = enabled
    }

    override suspend fun setReducedMotion(enabled: Boolean) {
        _reducedMotion.value = enabled
    }

    override suspend fun setLastFormat(codec: String, resolution: Int) {
        _lastFormatCodec.value = codec
        _lastFormatResolution.value = resolution
    }

    override suspend fun setSubtitlesEnabled(enabled: Boolean) {
        _subtitlesEnabled.value = enabled
    }

    override suspend fun clearAll() {
        _downloadTreeUri.value = ""
        _filenameTemplate.value = DEFAULT_FILENAME_TEMPLATE
        _defaultSubtitleMode.value = DefaultSubtitleMode.NONE
        _theme.value = AppTheme.DARK
        _accent.value = AccentName.COBALT
        _comfortable.value = false
        _reducedMotion.value = false
        _lastFormatCodec.value = ""
        _lastFormatResolution.value = 0
        _subtitlesEnabled.value = false
    }

    /** Point-in-time view for assertions; Flows remain the production API. */
    fun snapshot(): PreferencesSnapshot =
        PreferencesSnapshot(
            downloadTreeUri = _downloadTreeUri.value,
            filenameTemplate = _filenameTemplate.value,
            defaultSubtitleMode = _defaultSubtitleMode.value,
            theme = _theme.value,
            accent = _accent.value,
            comfortable = _comfortable.value,
            reducedMotion = _reducedMotion.value,
            lastFormatCodec = _lastFormatCodec.value,
            lastFormatResolution = _lastFormatResolution.value,
            subtitlesEnabled = _subtitlesEnabled.value,
        )

    data class PreferencesSnapshot(
        val downloadTreeUri: String,
        val filenameTemplate: String,
        val defaultSubtitleMode: DefaultSubtitleMode,
        val theme: AppTheme,
        val accent: AccentName,
        val comfortable: Boolean,
        val reducedMotion: Boolean,
        val lastFormatCodec: String = "",
        val lastFormatResolution: Int = 0,
        val subtitlesEnabled: Boolean = false,
    )
}
