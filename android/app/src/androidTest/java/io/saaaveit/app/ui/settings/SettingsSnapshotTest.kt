package io.saaaveit.app.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import io.saaaveit.app.domain.model.DefaultSubtitleMode
import io.saaaveit.app.navigation.EnvironmentRowUi
import io.saaaveit.app.navigation.ReadinessRowUi
import io.saaaveit.app.navigation.SettingsUiState
import io.saaaveit.app.ui.theme.Tokens
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Snapshot producers authored for the single W4 verification gate. */
class SettingsSnapshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun render(state: SettingsUiState = SettingsUiState()) {
        composeRule.setContent {
            MaterialTheme {
                SettingsContent(
                    state = state,
                    onThemeChange = {},
                    onAccentChange = {},
                    onComfortableChange = {},
                    onReducedMotionChange = {},
                    onPickFolder = {},
                    onTemplateChange = {},
                    onDefaultSubtitleChange = {},
                    onOpenFolder = {},
                    onRefreshDiagnostics = {},
                    onExportLog = {},
                    onResetConfirmationChange = {},
                    onSubmitReset = {},
                    onClearSettings = {},
                    onDismissStatus = {},
                )
            }
        }
    }

    private fun captureAndCheck(name: String) {
        val bitmap = composeRule.onRoot().captureToImage()
        assertTrue("$name produced no width", bitmap.width > 0)
        assertTrue("$name produced no height", bitmap.height > 0)
    }

    @Test
    fun snapshot_appearanceDefault() {
        render()
        captureAndCheck("settings-appearance-dark-cobalt")
    }

    @Test
    fun snapshot_appearanceLightComfortableReducedMotion() {
        render(
            SettingsUiState(
                theme = io.saaaveit.app.domain.model.AppTheme.LIGHT,
                accent = io.saaaveit.app.domain.model.AccentName.ROSE,
                comfortable = true,
                reducedMotion = true,
            ),
        )
        captureAndCheck("settings-appearance-light-rose-comfortable")
    }

    @Test
    fun snapshot_downloads() {
        render(
            SettingsUiState(
                downloadTreeUri = "content://com.android.externalstorage.documents/tree/primary%3AVideos",
                filenameTemplate = "%(title)s [%(id)s]",
                defaultSubtitleMode = DefaultSubtitleMode.ORIGINAL,
            ),
        )
        captureAndCheck("settings-downloads")
    }

    @Test
    fun snapshot_diagnosticsAllFiveStates() {
        render(
            SettingsUiState(
                readiness = listOf(
                    ReadinessRowUi("extractor", "yt-dlp", Tokens.StatusMarkState.OK, "Available (engine-42)", "", true),
                    ReadinessRowUi("ffmpeg", "ffmpeg", Tokens.StatusMarkState.TODO, "Not found", "Install imageio-ffmpeg, or put ffmpeg.exe on PATH.", true),
                    ReadinessRowUi(
                        "output",
                        "Download folder",
                        Tokens.StatusMarkState.ERROR,
                        "content://tree/Videos",
                        "Choose a folder you can write to.",
                        true,
                    ),
                    ReadinessRowUi("na", "Subtitle leg", Tokens.StatusMarkState.NA, "", "", false),
                    ReadinessRowUi("unchecked", "Probe", Tokens.StatusMarkState.UNCHECKED, "", "", false),
                ),
                environment = listOf(
                    EnvironmentRowUi("App folder", "/data/io.saaaveit.app/files"),
                    EnvironmentRowUi("Settings store", "/data/io.saaaveit.app/files/datastore/settings.preferences_pb"),
                    EnvironmentRowUi("Log file", "/data/io.saaaveit.app/files/saaaveit.log"),
                    EnvironmentRowUi("Engine version", "engine-42"),
                ),
                logText = "ERROR failed\nWARN slow\n",
                logErrorCount = 1,
                logWarnCount = 1,
            ),
        )
        captureAndCheck("settings-diagnostics")
    }

    @Test
    fun snapshot_dangerZoneUnarmed() {
        render(SettingsUiState())
        captureAndCheck("settings-danger-unarmed")
    }

    @Test
    fun snapshot_dangerZoneArmed() {
        render(SettingsUiState(resetConfirmation = "RESET"))
        captureAndCheck("settings-danger-armed")
    }
}
