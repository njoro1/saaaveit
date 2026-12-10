// AUTHORED, NOT RUN (W4 gate only).
// Relocated verbatim from ui/components/qa/ComponentSnapshotTest.kt.template;
// the template is intentionally left in place as the authored source of record.
// Needs Roborazzi + Robolectric + native graphics: see ui/theme/qa/SNAPSHOT_SETUP.md.
package io.saaaveit.app.ui.components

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
import io.saaaveit.app.ui.theme.LocalSaaaveitTokens
import io.saaaveit.app.ui.theme.SaaaveitTheme
import io.saaaveit.app.ui.theme.Tokens
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Component gallery: dark/light × six accents; reduced-motion sweep variant. */
@Ignore("W4 Roborazzi snapshot - capture setup pending")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w411dp-h891dp-normal-long-notround-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComponentSnapshotTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun gallery_all_themes_and_accents() {
        for (theme in AppTheme.entries) for (accent in AccentName.entries) {
            composeTestRule.setContent {
                SaaaveitTheme(theme = theme, accent = accent) { ComponentGallery() }
            }
            // W4: captureRoboImage pending Roborazzi classpath setup
            // composeTestRule.onRoot().captureRoboImage(...)
        }
    }

    @Test
    fun progress_and_motion_states() {
        for (reducedMotion in listOf(false, true)) {
            composeTestRule.setContent {
                SaaaveitTheme(reducedMotion = reducedMotion) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        ProgressBar(percent = 42, busy = true, stageText = "Downloading video…")
                        ProgressBar(percent = 100, busy = true, stageText = "Finishing…")
                        ProgressBar(indeterminate = true, busy = true, stageText = "Merging…")
                        SkeletonHero()
                        SkeletonRows()
                    }
                }
            }
            // W4: captureRoboImage pending Roborazzi classpath setup
            // composeTestRule.onRoot().captureRoboImage(...)
        }
    }
}

@Composable
private fun ComponentGallery() {
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text("Buttons", style = LocalSaaaveitTokens.current.typography.styles.title)
        for (variant in AppButtonVariant.entries) {
            AppButton(label = variant.name.lowercase(), onClick = {}, variant = variant)
        }
        AppButton(onClick = {}, icon = SaaaveitIcons.Search, contentDescription = "Search")
        AppCard(title = "Format", note = "Pick the exact stream you want") {
            Text("Best (any) · 720p", style = LocalSaaaveitTokens.current.typography.styles.body)
        }
        SegmentedControl(
            segments = listOf(Segment("a", "A"), Segment("b", "B"), Segment("c", "C", enabled = false)),
            selected = "a",
            onSelect = {},
        )
        AppSwitch(checked = true, onCheckedChange = {}, label = "Comfortable")
        CompactTextField(value = "https://…", onValueChange = {}, label = "URL", monospaced = true)
        AppPicker(
            label = "Codec",
            options = listOf("Best", "AV1", "VP9"),
            selected = "AV1",
            onSelected = {},
        )
        for (tone in Tokens.SemanticTone.entries) {
            Chip(label = tone.wireValue, tone = tone)
        }
        for (state in Tokens.StatusMarkState.entries) {
            StatusMark(state = state)
        }
        EmptyState(
            title = "No formats yet",
            body = "Inspect a video to see the formats it offers.",
            actionLabel = "Inspect",
        )
    }
}
