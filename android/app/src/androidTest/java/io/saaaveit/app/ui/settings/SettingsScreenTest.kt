package io.saaaveit.app.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import io.saaaveit.app.domain.model.DefaultSubtitleMode
import io.saaaveit.app.navigation.EnvironmentRowUi
import io.saaaveit.app.navigation.ReadinessRowUi
import io.saaaveit.app.navigation.SettingsUiState
import io.saaaveit.app.ui.theme.Tokens
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Authored for the W4 gate; not executed during W0–W3. */
class SettingsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private class Calls {
        var theme: AppTheme? = null
        var accent: AccentName? = null
        var comfortable: Boolean? = null
        var reducedMotion: Boolean? = null
        var template: String = ""
        var subtitleMode: DefaultSubtitleMode? = null
        var pickFolder = 0
        var openFolder = 0
        var exportLog = 0
        var refresh = 0
        var resetText: String = ""
        var submit = 0
        var clear = 0
    }

    private fun render(state: SettingsUiState = SettingsUiState(), calls: Calls = Calls()) {
        composeRule.setContent {
            MaterialTheme {
                SettingsContent(
                    state = state,
                    onThemeChange = { calls.theme = it },
                    onAccentChange = { calls.accent = it },
                    onComfortableChange = { calls.comfortable = it },
                    onReducedMotionChange = { calls.reducedMotion = it },
                    onPickFolder = { calls.pickFolder++ },
                    onTemplateChange = { calls.template = it },
                    onDefaultSubtitleChange = { calls.subtitleMode = it },
                    onOpenFolder = { calls.openFolder++ },
                    onRefreshDiagnostics = { calls.refresh++ },
                    onExportLog = { calls.exportLog++ },
                    onResetConfirmationChange = { calls.resetText = it },
                    onSubmitReset = { calls.submit++ },
                    onClearSettings = { calls.clear++ },
                    onDismissStatus = {},
                )
            }
        }
    }

    @Test
    fun appearance_hasSixSwatchesWithCobaltSelectedAndTwoThemeChoices() {
        val calls = Calls()
        render(SettingsUiState(), calls)
        listOf("cobalt", "iris", "azure", "mint", "amber", "rose").forEach { accent ->
            composeRule.onNodeWithTag("settings.accent.$accent").assertExists()
        }
        composeRule.onNodeWithTag("settings.accent.cobalt").assertIsSelected()
        composeRule.onNodeWithTag("settings.theme.dark").assertIsSelected()
        composeRule.onNodeWithTag("settings.theme.light").performClick()
        assertEquals(AppTheme.LIGHT, calls.theme)
        composeRule.onNodeWithTag("settings.accent.rose").performClick()
        assertEquals(AccentName.ROSE, calls.accent)
    }

    @Test
    fun appearance_hasNoComfortableOrReducedMotionOptions() {
        val calls = Calls()
        render(SettingsUiState(), calls)
        composeRule.onNodeWithTag("settings.comfortable").assertDoesNotExist()
        composeRule.onNodeWithTag("settings.reducedMotion").assertDoesNotExist()
        composeRule.onNodeWithText("Comfortable spacing").assertDoesNotExist()
        composeRule.onNodeWithText("Reduced motion").assertDoesNotExist()
    }

    @Test
    fun downloads_showFolderTemplateAndFourSubtitleModes() {
        val calls = Calls()
        render(
            SettingsUiState(
                downloadTreeUri = "content://tree/Videos",
                filenameTemplate = "%(title)s [%(id)s]",
                defaultSubtitleMode = DefaultSubtitleMode.AUTO,
                subtitlesEnabled = true,
            ),
            calls,
        )
        composeRule.onNodeWithText("Videos").assertExists()
        composeRule.onNodeWithTag("settings.filenameTemplate").performTextReplacement("%(title)s [%(id)s]x")
        assertEquals("%(title)s [%(id)s]x", calls.template)
        composeRule.onNodeWithTag("settings.saveFolder").performScrollTo().performClick()
        assertEquals(1, calls.pickFolder)
        composeRule.onNodeWithTag("settings.defaultSubtitleTrack").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Original").performClick()
        composeRule.waitForIdle()
        assertEquals(DefaultSubtitleMode.ORIGINAL, calls.subtitleMode)
    }

    @Test
    fun diagnostics_renderReadinessEnvironmentScoreAndLogActions() {
        val calls = Calls()
        val rows = listOf(
            ReadinessRowUi("extractor", "yt-dlp", Tokens.StatusMarkState.TODO, "Not found", "Install it with: pip install yt-dlp", true),
            ReadinessRowUi("ffmpeg", "ffmpeg", Tokens.StatusMarkState.UNCHECKED, "Not found", "Install imageio-ffmpeg, or put ffmpeg.exe on PATH.", false),
            ReadinessRowUi("output", "Download folder", Tokens.StatusMarkState.OK, "content://tree/Videos", "Choose a folder you can write to.", true),
        )
        render(
            SettingsUiState(
                readiness = rows,
                environment = listOf(
                    EnvironmentRowUi("App folder", "/data/io.saaaveit.app/files"),
                    EnvironmentRowUi("Settings store", "/data/io.saaaveit.app/files/datastore"),
                    EnvironmentRowUi("Log file", "/data/io.saaaveit.app/files/saaaveit.log"),
                    EnvironmentRowUi("Engine version", "engine-42"),
                ),
                engineVersion = "engine-42",
                logText = "ERROR failed\nWARN slow\n",
                logErrorCount = 1,
                logWarnCount = 1,
                logPath = "/data/io.saaaveit.app/files/saaaveit.log",
            ),
            calls,
        )
        composeRule.onNodeWithTag("settings.advancedToggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings.readiness.extractor").assertExists()
        composeRule.onNodeWithTag("settings.readiness.ffmpeg").assertExists()
        composeRule.onNodeWithTag("settings.readiness.output").assertExists()
        composeRule.onNodeWithText("not checked").assertExists()
        composeRule.onNodeWithText("n/a").assertDoesNotExist()
        composeRule.onNodeWithText("1 to sort out").assertExists()
        composeRule.onNodeWithText("engine-42").assertExists()
        composeRule.onNodeWithTag("settings.openFolder").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings.exportLog").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(1, calls.openFolder)
        assertEquals(1, calls.exportLog)
        composeRule.onNodeWithTag("settings.viewLog").performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching { composeRule.onNodeWithTag("settings.logText").assertExists() }.isSuccess
        }
        assertEquals(1, calls.refresh)
    }

    @Test
    fun dangerZone_requiresExactTypedReset_input() {
        val calls = Calls()
        render(SettingsUiState(resetConfirmation = "reset"), calls)
        composeRule.onNodeWithTag("settings.advancedToggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings.clearSettings").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("settings.resetConfirmation").performTextReplacement("resetRESET")
        assertEquals("resetRESET", calls.resetText)
    }

    @Test
    fun dangerZone_requiresExactTypedReset_confirm() {
        val calls = Calls()
        render(SettingsUiState(resetConfirmation = "RESET"), calls)
        composeRule.onNodeWithTag("settings.advancedToggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings.clearSettings").performScrollTo().assertIsEnabled()
        composeRule.onNodeWithTag("settings.clearSettings").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(1, calls.clear)
    }

    @Test
    fun noShortcutCardAndNoQuickActionsSheetOnMobile() {
        render(SettingsUiState())
        composeRule.onNodeWithText("Shortcuts").assertDoesNotExist()
        composeRule.onNodeWithText("Reset all").assertDoesNotExist()
        composeRule.onNodeWithText("Quick actions").assertDoesNotExist()
    }
}
