package io.saaaveit.app.ui.settings

import io.saaaveit.app.data.repository.PreferencesRepository
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import io.saaaveit.app.domain.model.DefaultSubtitleMode
import io.saaaveit.app.ui.theme.Tokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Authored for W4 only — not executed during W0–W3. */
class SettingsViewModelTest {
    private val prefs = FakePreferencesRepository()
    private val system = FakeSettingsSystem()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = SettingsViewModel(prefs, system)

    @Test
    fun `defaults are dark cobalt default template and none subtitle mode`() = runTest {
        val state = viewModel().uiState.value
        assertEquals(AppTheme.DARK, state.theme)
        assertEquals(AccentName.COBALT, state.accent)
        assertEquals("%(title)s [%(id)s]", state.filenameTemplate)
        assertEquals(DefaultSubtitleMode.NONE, state.defaultSubtitleMode)
        assertFalse(state.comfortable)
        assertFalse(state.reducedMotion)
        assertFalse(state.canClearSettings)
    }

    @Test
    fun `appearance and downloads autosave without a save button`() = runTest {
        val vm = viewModel()
        vm.setTheme(AppTheme.LIGHT)
        vm.setAccent(AccentName.ROSE)
        vm.setComfortable(true)
        vm.setReducedMotion(true)
        vm.setFilenameTemplate("%(id)s")
        vm.setDefaultSubtitleMode(DefaultSubtitleMode.ORIGINAL)

        assertEquals(AppTheme.LIGHT, prefs.themeFlow.value)
        assertEquals(AccentName.ROSE, prefs.accentFlow.value)
        assertTrue(prefs.comfortableFlow.value)
        assertTrue(prefs.reducedMotionFlow.value)
        assertEquals("%(id)s", prefs.templateFlow.value)
        assertEquals(DefaultSubtitleMode.ORIGINAL, prefs.subtitleFlow.value)
    }

    @Test
    fun `empty filename template falls back to the default`() = runTest {
        val vm = viewModel()
        vm.setFilenameTemplate("   ")
        assertEquals("%(title)s [%(id)s]", vm.uiState.value.filenameTemplate)
        assertEquals("%(title)s [%(id)s]", prefs.templateFlow.value)
    }

    @Test
    fun `picked SAF folder is persisted and refreshes readiness`() = runTest {
        val vm = viewModel()
        vm.onFolderPicked("content://tree/primary")
        assertTrue(system.persisted.contains("content://tree/primary"))
        assertEquals("content://tree/primary", prefs.treeFlow.value)
        assertEquals(Tokens.StatusMarkState.OK, vm.uiState.value.readiness.first { it.id == "output" }.state)
    }

    @Test
    fun `unwritable folder is rejected without changing the stored value`() = runTest {
        system.rejectPersist = true
        val vm = viewModel()
        vm.onFolderPicked("content://tree/denied")
        assertTrue(prefs.treeFlow.value.isEmpty())
        assertTrue(vm.uiState.value.statusMessage.isNotEmpty())
    }

    @Test
    fun `readiness rows and environment rows are rendered from the probe`() = runTest {
        val vm = viewModel()
        val state = vm.uiState.value
        assertEquals(listOf("extractor", "ffmpeg", "output"), state.readiness.map { it.id })
        assertEquals(Tokens.StatusMarkState.OK, state.readiness[0].state)
        assertEquals("", state.readiness[0].hint)
        assertEquals(Tokens.StatusMarkState.UNCHECKED, state.readiness[1].state)
        assertEquals(Tokens.StatusMarkState.TODO, state.readiness[2].state)
        assertEquals("1 to sort out", state.readinessScore)
        assertEquals(
            listOf("App folder", "Settings store", "Log file", "Engine version"),
            state.environment.map { it.label },
        )
        assertEquals("engine-42", state.engineVersion)
        assertTrue(state.logText.contains("ERROR"))
        assertEquals(1, state.logErrorCount)
        assertEquals(2, state.logWarnCount)
    }

    @Test
    fun `danger zone arms only on exact RESET and Enter fires only when armed`() = runTest {
        val vm = viewModel()
        vm.onResetConfirmationChange("reset")
        vm.submitResetConfirmation()
        assertEquals(0, prefs.clearCount)
        assertFalse(vm.uiState.value.canClearSettings)
        vm.onResetConfirmationChange("RESET")
        assertTrue(vm.uiState.value.canClearSettings)
        vm.submitResetConfirmation()
        assertEquals(1, prefs.clearCount)
        assertEquals("", vm.uiState.value.resetConfirmation)
        assertEquals("Stored settings cleared.", vm.uiState.value.statusMessage)
        assertEquals(AccentName.COBALT, vm.uiState.value.accent)
    }

    @Test
    fun `export log uses the share intent port and reports the outcome`() = runTest {
        val vm = viewModel()
        vm.exportLog()
        assertEquals(1, system.exportCount)
        assertEquals("saaaveit.log", system.exportedFileName)
        assertTrue(system.exportedText.contains("ERROR"))
        assertEquals("Log exported.", vm.uiState.value.statusMessage)
    }
}

class FakePreferencesRepository : PreferencesRepository {
    val treeFlow = MutableStateFlow("")
    val templateFlow = MutableStateFlow("%(title)s [%(id)s]")
    val subtitleFlow = MutableStateFlow(DefaultSubtitleMode.NONE)
    val themeFlow = MutableStateFlow(AppTheme.DARK)
    val accentFlow = MutableStateFlow(AccentName.COBALT)
    val comfortableFlow = MutableStateFlow(false)
    val reducedMotionFlow = MutableStateFlow(false)
    var clearCount: Int = 0
        private set

    override val downloadTreeUri = treeFlow
    override val filenameTemplate = templateFlow
    override val defaultSubtitleMode = subtitleFlow
    override val theme = themeFlow
    override val accent = accentFlow
    override val comfortable = comfortableFlow
    override val reducedMotion = reducedMotionFlow
    override val lastFormatCodec = MutableStateFlow("")
    override val lastFormatResolution = MutableStateFlow(0)
    override val subtitlesEnabled = MutableStateFlow(false)

    override suspend fun setDownloadTreeUri(uri: String) { treeFlow.value = uri }

    override suspend fun setFilenameTemplate(value: String) { templateFlow.value = value }

    override suspend fun setDefaultSubtitleMode(value: DefaultSubtitleMode) { subtitleFlow.value = value }

    override suspend fun setTheme(value: AppTheme) { themeFlow.value = value }

    override suspend fun setAccent(value: AccentName) { accentFlow.value = value }

    override suspend fun setComfortable(value: Boolean) { comfortableFlow.value = value }

    override suspend fun setReducedMotion(value: Boolean) { reducedMotionFlow.value = value }

    override suspend fun setLastFormat(codec: String, resolution: Int) {
        lastFormatCodec.value = codec
        lastFormatResolution.value = resolution
    }

    override suspend fun setSubtitlesEnabled(enabled: Boolean) {
        subtitlesEnabled.value = enabled
    }

    override suspend fun clearAll() { clearCount++ }
}

class FakeSettingsSystem : SettingsSystem {
    val persisted = mutableListOf<String>()
    var rejectPersist: Boolean = false
    var exportCount: Int = 0
        private set
    var exportedText: String = ""
        private set
    var exportedFileName: String = ""
        private set

    override fun appFolder() = "/data/user/0/io.saaaveit.app/files"

    override fun settingsStorePath() = "/data/user/0/io.saaaveit.app/files/datastore/settings.preferences_pb"

    override fun logPath() = "/data/user/0/io.saaaveit.app/files/saaaveit.log"

    override fun readLog() = "ERROR failed\nWARN slow\nWARN retry\n"

    override fun logCounts() = 1 to 2

    override fun probe() = SettingsProbe(
        Tokens.StatusMarkState.OK,
        Tokens.StatusMarkState.UNCHECKED,
        Tokens.StatusMarkState.OK,
    )

    override fun engineVersion() = "engine-42"

    override fun persistFolderPermission(uriString: String): Boolean {
        if (rejectPersist) return false
        persisted.add(uriString)
        return true
    }

    override fun openDownloadFolder(uriString: String) = true

    override fun exportLog(text: String, fileName: String): Boolean {
        exportCount++
        exportedText = text
        exportedFileName = fileName
        return true
    }
}
