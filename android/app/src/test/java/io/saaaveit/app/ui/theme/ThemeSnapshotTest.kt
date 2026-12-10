// AUTHORED, NOT RUN (ANDROID_PLAN.md §9: snapshots execute once in W4).
// Relocated verbatim from ui/theme/qa/ThemeSnapshotTest.kt.template; the
// template is intentionally left in place as the authored source of record.
// Needs Roborazzi + Robolectric + native graphics: see ui/theme/qa/SNAPSHOT_SETUP.md.
package io.saaaveit.app.ui.theme

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import io.saaaveit.app.ui.components.AppButton
import io.saaaveit.app.ui.components.AppButtonVariant
import io.saaaveit.app.ui.components.AppCard
import io.saaaveit.app.ui.components.AppSwitch
import io.saaaveit.app.ui.components.Chip
import io.saaaveit.app.ui.components.ProgressBar
import io.saaaveit.app.ui.components.Segment
import io.saaaveit.app.ui.components.SegmentedControl
import io.saaaveit.app.ui.components.StatusMark
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** dark/light × six accents, plus comfortable and reduced-motion variants. */
@Ignore("W4 Roborazzi snapshot - capture setup pending")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w411dp-h891dp-normal-long-notround-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeSnapshotTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun all_themes_and_accents() {
        for (theme in AppTheme.entries) {
            for (accent in AccentName.entries) {
                composeTestRule.setContent {
                    SaaaveitTheme(theme = theme, accent = accent) { ThemeDemo() }
                }
                // W4: captureRoboImage pending Roborazzi classpath setup
                // composeTestRule.onRoot().captureRoboImage(...)
            }
        }
    }

    @Test
    fun comfortable_and_reduced_motion_variants() {
        for (comfortable in listOf(false, true)) {
            for (reducedMotion in listOf(false, true)) {
                composeTestRule.setContent {
                    SaaaveitTheme(
                        theme = AppTheme.DARK,
                        accent = AccentName.COBALT,
                        comfortable = comfortable,
                        reducedMotion = reducedMotion,
                    ) { ThemeDemo() }
                }
                // W4: captureRoboImage pending Roborazzi classpath setup
                // composeTestRule.onRoot().captureRoboImage(...)
            }
        }
    }
}

@Composable
private fun ThemeDemo() {
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text("Download", style = LocalSaaaveitTokens.current.typography.styles.h1)
        AppCard(title = "Video", note = "Paste a video URL, then inspect the formats.") {
            Text("Sample row", style = LocalSaaaveitTokens.current.typography.styles.body)
            AppButton(label = "Inspect", onClick = {}, variant = AppButtonVariant.PRIMARY)
        }
        SegmentedControl(
            segments = listOf(
                Segment("all", "All"),
                Segment("manual", "Manual"),
                Segment("auto", "Auto", enabled = false),
            ),
            selected = "all",
            onSelect = {},
        )
        AppSwitch(checked = true, onCheckedChange = {}, label = "Reduced motion")
        Chip(label = "AV1", tone = Tokens.SemanticTone.ACC)
        StatusMark(state = Tokens.StatusMarkState.OK)
        StatusMark(state = Tokens.StatusMarkState.TODO)
        StatusMark(state = Tokens.StatusMarkState.ERROR)
        StatusMark(state = Tokens.StatusMarkState.NA)
        StatusMark(state = Tokens.StatusMarkState.UNCHECKED)
        ProgressBar(percent = 42, busy = true, stageText = "Downloading video…")
        ProgressBar(indeterminate = true, busy = true, stageText = "Merging…")
    }
}
