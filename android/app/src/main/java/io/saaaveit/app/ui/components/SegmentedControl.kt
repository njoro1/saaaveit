package io.saaaveit.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.saaaveit.app.ui.theme.LocalSaaaveitTokens

data class Segment<T>(val value: T, val label: String, val enabled: Boolean = true)

/**
 * Arrow-key steppable segmented control. Disabled segments stay visible but
 * inert. Selected text uses `accentOnTint` on `accentSoft` â€” never raw accent
 * on its own tint (the F7 contrast failure).
 */
@Composable
fun <T> SegmentedControl(
    segments: List<Segment<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    val tokens = LocalSaaaveitTokens.current
    val focusRequesters = remember(segments.size) { List(segments.size) { FocusRequester() } }

    fun nextEnabled(
        from: Int,
        delta: Int,
    ): Int? {
        var index = from
        repeat(segments.size) {
            index = (index + delta + segments.size) % segments.size
            if (segments[index].enabled) return index
        }
        return null
    }

    fun handle(
        index: Int,
        event: KeyEvent,
    ): Boolean {
        val segment = segments[index]
        return when (event.key) {
            Key.DirectionRight, Key.DirectionDown -> {
                nextEnabled(index, 1)?.let {
                    onSelect(segments[it].value)
                    focusRequesters[it].requestFocus()
                }
                true
            }
            Key.DirectionLeft, Key.DirectionUp -> {
                nextEnabled(index, -1)?.let {
                    onSelect(segments[it].value)
                    focusRequesters[it].requestFocus()
                }
                true
            }
            Key.Enter, Key.Spacebar -> {
                if (segment.enabled) onSelect(segment.value)
                true
            }
            else -> false
        }
    }

    Row(
        modifier =
            modifier
                .selectableGroup()
                .background(tokens.colors.surfaceAlt, RoundedCornerShape(tokens.radii.sm))
                .testTag(ComponentTags.SEGMENTED)
                .semantics {
                    if (label != null) contentDescription = label
                },
    ) {
        segments.forEachIndexed { index, segment ->
            val isSelected = segment.value == selected
            val background =
                if (isSelected) {
                    Color(tokens.accents.accentSoft.toInt())
                } else {
                    Color.Transparent
                }
            val textColor =
                if (isSelected) {
                    Color(tokens.accents.accentOnTint.toInt())
                } else {
                    tokens.colors.textDim
                }
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = tokens.dimensions.minTouchTarget)
                        .focusRequester(focusRequesters[index])
                        .focusable(enabled = segment.enabled)
                        .onKeyEvent { handle(index, it) }
                        .selectable(
                            selected = isSelected,
                            enabled = segment.enabled,
                            role = Role.Tab,
                            onClick = { onSelect(segment.value) },
                        )
                        .background(background, RoundedCornerShape(tokens.radii.sm))
                        .padding(horizontal = tokens.spacing.sm, vertical = tokens.spacing.xs)
                        .testTag(ComponentTags.forSurface(ComponentTags.SEGMENT, segment.label)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = segment.label,
                    style = tokens.typography.styles.label,
                    color = if (segment.enabled) textColor else tokens.colors.textMuted,
                    maxLines = 1,
                )
            }
        }
    }
}
