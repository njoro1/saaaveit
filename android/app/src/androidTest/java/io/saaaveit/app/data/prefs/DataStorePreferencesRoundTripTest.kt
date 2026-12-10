package io.saaaveit.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import io.saaaveit.app.domain.model.DefaultSubtitleMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Separate store name so this suite cannot perturb the app's real settings. */
private val Context.roundTripStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings_roundtrip_test",
)

/**
 * Real-DataStore round trip (plan §6.3), authored in W1 and executed in W4.
 * Instrumented for the same reason as the Room suite: no Robolectric in the
 * pinned version catalog. All seven keys, the six accents and the cobalt
 * default are asserted.
 */
@RunWith(AndroidJUnit4::class)
class DataStorePreferencesRoundTripTest {
    private lateinit var repository: DataStorePreferencesRepository
    private lateinit var store: DataStore<Preferences>

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        store = context.roundTripStore
        repository = DataStorePreferencesRepository(store)
        runBlocking { repository.clearAll() }
    }

    @Test
    fun defaultsMatchPlan63() = runTest {
        assertEquals("", repository.downloadTreeUri.first())
        assertEquals(DEFAULT_FILENAME_TEMPLATE, repository.filenameTemplate.first())
        assertEquals(DefaultSubtitleMode.NONE, repository.defaultSubtitleMode.first())
        assertEquals(AppTheme.DARK, repository.theme.first())
        assertEquals(AccentName.COBALT, repository.accent.first())
        assertEquals(false, repository.comfortable.first())
        assertEquals(false, repository.reducedMotion.first())
    }

    @Test
    fun everyKeySurvivesAWriteThenRead() = runTest {
        repository.setDownloadTreeUri("content://tree")
        repository.setFilenameTemplate("%(title)s - %(id)s")
        repository.setDefaultSubtitleMode(DefaultSubtitleMode.MANUAL)
        repository.setTheme(AppTheme.LIGHT)
        repository.setAccent(AccentName.IRIS)
        repository.setComfortable(true)
        repository.setReducedMotion(true)

        assertEquals("content://tree", repository.downloadTreeUri.first())
        assertEquals("%(title)s - %(id)s", repository.filenameTemplate.first())
        assertEquals(DefaultSubtitleMode.MANUAL, repository.defaultSubtitleMode.first())
        assertEquals(AppTheme.LIGHT, repository.theme.first())
        assertEquals(AccentName.IRIS, repository.accent.first())
        assertEquals(true, repository.comfortable.first())
        assertEquals(true, repository.reducedMotion.first())

        AccentName.entries.forEach { accent ->
            repository.setAccent(accent)
            assertEquals(accent, repository.accent.first())
        }

        repository.clearAll()
        assertEquals(AccentName.COBALT, repository.accent.first())
        assertEquals(DEFAULT_FILENAME_TEMPLATE, repository.filenameTemplate.first())
    }

    @Test
    fun unknownWireValuesFallBackToDefaults() = runTest {
        store.edit { prefs ->
            prefs[PreferencesKeys.ACCENT] = "violet"
            prefs[PreferencesKeys.THEME] = "sepia"
            prefs[PreferencesKeys.DEFAULT_SUBTITLE_MODE] = "sometimes"
            prefs[PreferencesKeys.FILENAME_TEMPLATE] = ""
        }
        assertEquals(AccentName.COBALT, repository.accent.first())
        assertEquals(AppTheme.DARK, repository.theme.first())
        assertEquals(DefaultSubtitleMode.NONE, repository.defaultSubtitleMode.first())
        assertEquals(DEFAULT_FILENAME_TEMPLATE, repository.filenameTemplate.first())
    }
}
