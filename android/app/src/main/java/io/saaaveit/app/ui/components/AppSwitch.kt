@file:OptIn(ExperimentalFoundationApi::class)

package io.saaaveit.app.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.saaaveit.app.ui.theme.LocalSaaaveitTokens

/** Material 3 switch with the focus ring drawn OUTSIDE the track (desktop Â§9). */
@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    enabled: Boolean = true,
) {
    val tokens = LocalSaaaveitTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Box(
        modifier =
            modifier
                .heightIn(min = tokens.dimensions.minTouchTarget)
                .testTag(ComponentTags.SWITCH)
                .padding(tokens.spacing.xs)
                .drawBehind {
                    if (focused) {
                        drawRoundRect(
                            color = Color(tokens.accents.accentLine.toInt()),
                            topLeft = Offset.Zero,
                            size = Size(size.width, size.height),
                            cornerRadius = CornerRadius(tokens.radii.sm.toPx()),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            interactionSource = interactionSource,
            colors =
                SwitchDefaults.colors(
                    checkedThumbColor = Color(tokens.accents.accentInk.toInt()),
                    checkedTrackColor = Color(tokens.accents.accent.toInt()),
                    uncheckedThumbColor = tokens.colors.textMuted,
                    uncheckedTrackColor = tokens.colors.inset,
                    uncheckedBorderColor = tokens.colors.borderStrong,
                ),
            modifier =
                Modifier.semantics {
                    if (label != null) contentDescription = label
                },
        )
    }
}
