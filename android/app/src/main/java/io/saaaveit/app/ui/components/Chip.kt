package io.saaaveit.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.saaaveit.app.ui.theme.LocalSaaaveitTokens
import io.saaaveit.app.ui.theme.Tokens

/**
 * Tone chip from Theme.qml's `toneColor/toneTint/toneBorder` mapping. For the
 * accent tone the label uses `accentOnTint` on `accentSoft`; raw accent is a
 * shape, never a word on a tint. A clickable chip presents as a Button role.
 */
@Composable
fun Chip(
    label: String,
    modifier: Modifier = Modifier,
    tone: Tokens.SemanticTone = Tokens.SemanticTone.MUTED,
    selected: Boolean = false,
    clickable: Boolean = false,
    onClick: () -> Unit = {},
    icon: ImageVector? = null,
) {
    val tokens = LocalSaaaveitTokens.current
    val toneColors = tokens.tones.resolve(tone)
    val labelColor =
        if (tone == Tokens.SemanticTone.ACC) {
            Color(tokens.accents.accentOnTint.toInt())
        } else {
            toneColors.color
        }
    val container = if (selected) toneColors.tint else toneColors.tint.copy(alpha = 0.6f)
    val shape = RoundedCornerShape(tokens.radii.md)

    Surface(
        shape = shape,
        color = container,
        contentColor = labelColor,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier =
            modifier
                .heightIn(min = if (clickable) tokens.dimensions.minTouchTarget else tokens.dimensions.controlHeightSmall)
                .testTag(ComponentTags.forSurface(ComponentTags.CHIP, label))
                .semantics { this.selected = selected }
                .clickable(
                    enabled = clickable,
                    onClickLabel = label,
                    role = if (clickable) Role.Button else null,
                    onClick = onClick,
                ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = tokens.spacing.sm, vertical = tokens.spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(tokens.spacing.md))
            }
            Text(text = label, style = tokens.typography.styles.small, color = labelColor, maxLines = 1)
        }
    }
}
