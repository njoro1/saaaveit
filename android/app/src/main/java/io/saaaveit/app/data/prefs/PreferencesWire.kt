package io.saaaveit.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import io.saaaveit.app.domain.model.DefaultSubtitleMode

/** Default filename template — desktop parity (plan §6.3). */
const val DEFAULT_FILENAME_TEMPLATE = "%(title)s [%(id)s]"

/**
 * Logical key names from plan §6.3. These match desktop `store.settings()`;
 * the window and `ui/shortcuts` settings are deliberately not ported.
 */
object PreferencesKeys {
    val DOWNLOAD_TREE_URI = stringPreferencesKey("downloadTreeUri")
    val FILENAME_TEMPLATE = stringPreferencesKey("filenameTemplate")
    val DEFAULT_SUBTITLE_MODE = stringPreferencesKey("defaultSubtitleMode")
    val THEME = stringPreferencesKey("theme")
    val ACCENT = stringPreferencesKey("accent")
    val COMFORTABLE = booleanPreferencesKey("comfortable")
    val REDUCED_MOTION = booleanPreferencesKey("reducedMotion")
    val LAST_FORMAT_CODEC = stringPreferencesKey("lastFormatCodec")
    val LAST_FORMAT_RESOLUTION = intPreferencesKey("lastFormatResolution")
    val SUBTITLES_ENABLED = booleanPreferencesKey("subtitlesEnabled")
}

/** Single, app-scoped DataStore. The delegate must be declared at top level. */
internal val Context.saaaveitPreferencesStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
)

/**
 * Pure wire-value mapping. Keeping this independent of DataStore lets JVM unit
 * tests assert the six accents, the cobalt default and enum fallbacks without
 * an emulator. Unknown values fall back to defaults rather than throwing so a
 * future wire value cannot crash startup.
 */
internal object PreferencesWire {
    fun filenameTemplate(value: String?): String = value?.takeIf { it.isNotEmpty() } ?: DEFAULT_FILENAME_TEMPLATE

    fun subtitleMode(value: String?): DefaultSubtitleMode =
        DefaultSubtitleMode.entries.firstOrNull { it.wireValue == value }
            ?: DefaultSubtitleMode.NONE

    fun theme(value: String?): AppTheme = AppTheme.entries.firstOrNull { it.wireValue == value } ?: AppTheme.DARK

    /** Six picker choices; cobalt is the brand default from `Theme.qml`. */
    fun accent(value: String?): AccentName = AccentName.entries.firstOrNull { it.wireValue == value } ?: AccentName.COBALT

    fun boolean(value: Boolean?): Boolean = value ?: false
}
