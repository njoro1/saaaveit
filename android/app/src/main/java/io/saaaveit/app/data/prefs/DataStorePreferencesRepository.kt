package io.saaaveit.app.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import io.saaaveit.app.data.repository.PreferencesRepository
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import io.saaaveit.app.domain.model.DefaultSubtitleMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * DataStore-backed settings persistence for plan §6.3.
 *
 * Every getter is a Flow so the Settings screen autosaves and immediately
 * observes its own writes (desktop's 400 ms debounce is a UI concern). Enum
 * values are persisted as their `wireValue`; unknown values resolve to the
 * documented defaults instead of failing startup.
 */
@Suppress("TooManyFunctions")
class DataStorePreferencesRepository
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : PreferencesRepository {
        override val downloadTreeUri: Flow<String> = read(PreferencesKeys.DOWNLOAD_TREE_URI) { it.orEmpty() }

        override val filenameTemplate: Flow<String> =
            read(PreferencesKeys.FILENAME_TEMPLATE) {
                PreferencesWire.filenameTemplate(it)
            }

        override val defaultSubtitleMode: Flow<DefaultSubtitleMode> =
            read(PreferencesKeys.DEFAULT_SUBTITLE_MODE) { PreferencesWire.subtitleMode(it) }

        override val theme: Flow<AppTheme> = read(PreferencesKeys.THEME) { PreferencesWire.theme(it) }

        override val accent: Flow<AccentName> = read(PreferencesKeys.ACCENT) { PreferencesWire.accent(it) }

        override val comfortable: Flow<Boolean> =
            read(PreferencesKeys.COMFORTABLE) {
                PreferencesWire.boolean(it)
            }

        override val reducedMotion: Flow<Boolean> =
            read(PreferencesKeys.REDUCED_MOTION) {
                PreferencesWire.boolean(it)
            }

        override val lastFormatCodec: Flow<String> =
            read(PreferencesKeys.LAST_FORMAT_CODEC) { it.orEmpty() }

        override val lastFormatResolution: Flow<Int> =
            read(PreferencesKeys.LAST_FORMAT_RESOLUTION) { it ?: 0 }

        override val subtitlesEnabled: Flow<Boolean> =
            read(PreferencesKeys.SUBTITLES_ENABLED) { PreferencesWire.boolean(it) }

        private fun <S : Any, T> read(
            key: Preferences.Key<S>,
            default: (S?) -> T,
        ): Flow<T> = dataStore.data.map { prefs -> default(prefs[key]) }.distinctUntilChanged()

        override suspend fun setDownloadTreeUri(uri: String) = write(PreferencesKeys.DOWNLOAD_TREE_URI, uri)

        override suspend fun setFilenameTemplate(template: String) = write(PreferencesKeys.FILENAME_TEMPLATE, template)

        override suspend fun setDefaultSubtitleMode(mode: DefaultSubtitleMode) =
            write(
                PreferencesKeys.DEFAULT_SUBTITLE_MODE,
                mode.wireValue,
            )

        override suspend fun setTheme(theme: AppTheme) = write(PreferencesKeys.THEME, theme.wireValue)

        override suspend fun setAccent(accent: AccentName) = write(PreferencesKeys.ACCENT, accent.wireValue)

        override suspend fun setComfortable(enabled: Boolean) = write(PreferencesKeys.COMFORTABLE, enabled)

        override suspend fun setReducedMotion(enabled: Boolean) = write(PreferencesKeys.REDUCED_MOTION, enabled)

        override suspend fun setLastFormat(codec: String, resolution: Int) {
            dataStore.edit { prefs ->
                prefs[PreferencesKeys.LAST_FORMAT_CODEC] = codec
                prefs[PreferencesKeys.LAST_FORMAT_RESOLUTION] = resolution
            }
        }

        override suspend fun setSubtitlesEnabled(enabled: Boolean) = write(PreferencesKeys.SUBTITLES_ENABLED, enabled)

        override suspend fun clearAll() {
            dataStore.edit { it.clear() }
        }

        private suspend fun <T> write(
            key: Preferences.Key<T>,
            value: T,
        ) {
            dataStore.edit { it[key] = value }
        }
    }
