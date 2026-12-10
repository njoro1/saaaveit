package io.saaaveit.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.saaaveit.app.ui.theme.LocalSaaaveitTokens

/**
 * Level-1 elevation drawn as three stacked translucent rounded rectangles —
 * no blur shader (plan §8.5 / desktop §9). Overlays use [AppDialog] at level 3;
 * everything else stays flat.
 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    note: String? = null,
    headerExtra: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalSaaaveitTokens.current
    val shape = RoundedCornerShape(tokens.radii.card)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(bottom = tokens.spacing.xs)
                .drawBehind {
                    val color = tokens.colors.shadowColor.copy(alpha = tokens.colors.shadowOpacityCard)
                    val corner = CornerRadius(tokens.radii.card.toPx())
                    for (layer in 3 downTo 1) {
                        val dy = (layer * 2).dp.toPx()
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(0f, dy),
                            size = Size(size.width, size.height - dy),
                            cornerRadius = corner,
                        )
                    }
                },
    ) {
        Surface(
            shape = shape,
            color = tokens.colors.surface,
            contentColor = tokens.colors.text,
            border = BorderStroke(1.dp, tokens.colors.borderSoft),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .testTag(ComponentTags.CARD),
        ) {
            Column(modifier = Modifier.padding(tokens.spacing.lg)) {
                if (title != null || note != null || headerExtra != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            if (title != null) {
                                Text(
                                    text = title,
                                    style = tokens.typography.styles.h2,
                                    color = tokens.colors.text,
                                )
                            }
                            if (note != null) {
                                CardNote(note)
                            }
                        }
                        if (headerExtra != null) {
                            Spacer(Modifier.width(tokens.spacing.sm))
                            headerExtra()
                        }
                    }
                    Spacer(Modifier.height(tokens.spacing.md))
                }
                content()
            }
        }
    }
}

@Composable
private fun CardNote(note: String) {
    val tokens = LocalSaaaveitTokens.current
    var truncated by remember { mutableStateOf(false) }
    AppTooltip(text = note, enabled = truncated) {
        Text(
            text = note,
            style = tokens.typography.styles.body,
            color = tokens.colors.textDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result -> truncated = result.isLineEllipsized(result.lineCount - 1) },
        )
    }
}
