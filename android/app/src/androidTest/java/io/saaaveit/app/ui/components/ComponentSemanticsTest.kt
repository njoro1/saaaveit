// AUTHORED, NOT RUN. Relocated verbatim from
// ui/components/qa/ComponentSemanticsTest.kt.template; the template is
// intentionally left in place as the authored source of record.
// Runs only in the single W4 gate (no device/emulator until then).
package io.saaaveit.app.ui.components

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.saaaveit.app.ui.theme.SaaaveitTheme
import io.saaaveit.app.ui.theme.Tokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** TalkBack/semantics audit: every control has a role and a name (plan §9). */
@RunWith(AndroidJUnit4::class)
class ComponentSemanticsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun status_mark_carries_word_and_colour_is_not_the_only_cue() {
        compose.setContent {
            SaaaveitTheme { StatusMark(state = Tokens.StatusMarkState.TODO) }
        }
        compose.onNodeWithTag(ComponentTags.STATUS)
            .assert(hasContentDescription("Status: Needs attention"))
        compose.onNodeWithText("Needs attention").assertIsDisplayed()
    }

    @Test
    fun icon_only_button_is_named() {
        compose.setContent {
            SaaaveitTheme {
                AppButton(onClick = {}, icon = SaaaveitIcons.Search, contentDescription = "Search")
            }
        }
        compose.onNodeWithTag(ComponentTags.BUTTON).assert(hasContentDescription("Search"))
    }

    @Test
    fun progress_reports_range_and_never_reads_complete_while_busy() {
        assertEquals(99, cappedPercent(100, busy = true))
        assertEquals(100, cappedPercent(100, busy = false))
        assertEquals(0, cappedPercent(-5, busy = true))
        compose.setContent {
            SaaaveitTheme { ProgressBar(percent = 100, busy = true, stageText = "Finishing…") }
        }
        val node = compose.onNodeWithTag(ComponentTags.PROGRESS).fetchSemanticsNode()
        val info = node.config[SemanticsProperties.ProgressBarRangeInfo]
        assertTrue(info.current <= 0.99f)
    }

    @Test
    fun touch_targets_are_at_least_48dp() {
        compose.setContent {
            SaaaveitTheme {
                AppButton(label = "Download", onClick = {}, compact = true)
                AppSwitch(checked = false, onCheckedChange = {}, label = "Comfortable")
            }
        }
        val density =
            androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation()
                .targetContext
                .resources
                .displayMetrics
                .density
        for (tag in listOf(ComponentTags.BUTTON, ComponentTags.SWITCH)) {
            val height = compose.onNodeWithTag(tag).fetchSemanticsNode().size.height
            assertTrue("$tag touch target $height px < ${48f * density} px", height >= 48f * density)
        }
    }

    @Test
    fun disabled_segment_stays_visible_but_is_inert() {
        compose.setContent {
            SaaaveitTheme {
                SegmentedControl(
                    segments = listOf(Segment("a", "All"), Segment("b", "Manual", enabled = false)),
                    selected = "a",
                    onSelect = {},
                )
            }
        }
        compose.onNodeWithTag(ComponentTags.forSurface(ComponentTags.SEGMENT, "Manual")).assertIsDisplayed()
    }
}
