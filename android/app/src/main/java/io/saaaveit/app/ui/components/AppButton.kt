@file:OptIn(ExperimentalFoundationApi::class)

package io.saaaveit.app.ui.components
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.saaaveit.app.ui.theme.LocalSaaaveitTokens

enum class AppButtonVariant { DEFAULT, PRIMARY, DANGER, GHOST, LINK }

/**
 * Shared button. Press uses a 0.98 scale (never a size change), 90 ms, and is
 * suppressed under reduced motion. Icon-only buttons MUST pass
 * [contentDescription]; the tooltip is never the only name.
 */
@Composable
fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    icon: ImageVector? = null,
    contentDescription: String? = null,
    variant: AppButtonVariant = AppButtonVariant.DEFAULT,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    val tokens = LocalSaaaveitTokens.current
    require(label != null || contentDescription != null) {
        "Icon-only AppButton needs a contentDescription (accessibility Â§9)."
    }
    val name = label ?: contentDescription.orEmpty()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.98f else 1f,
        animationSpec = tween(durationMillis = if (tokens.reducedMotion) 0 else tokens.motion.press),
        label = "buttonPress",
    )

    val visualHeight: Dp =
        if (compact) {
            tokens.dimensions.controlHeightSmall
        } else {
            tokens.dimensions.controlHeight
        }
    val colors = buttonColors(variant, enabled, tokens)

    Box(
        modifier =
            modifier
                .heightIn(min = tokens.dimensions.minTouchTarget)
                .testTag(ComponentTags.BUTTON)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    if (label == null) this.contentDescription = name
                },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interactionSource,
            shape = RoundedCornerShape(tokens.radii.sm),
            color = colors.first,
            contentColor = colors.second,
            border = colors.third?.let { BorderStroke(1.dp, it) },
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
            modifier =
                Modifier
                    .height(visualHeight)
                    .graphicsLayerCompat(scale)
                    .clip(RoundedCornerShape(tokens.radii.sm))
                    .then(
                        if (variant == AppButtonVariant.PRIMARY || variant == AppButtonVariant.DANGER) {
                            Modifier.shadow(if (enabled) 2.dp else 0.dp, RoundedCornerShape(tokens.radii.sm))
                        } else {
                            Modifier
                        },
                    ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = tokens.spacing.md),
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = if (label == null) name else null,
                        modifier = Modifier.size(tokens.spacing.lg),
                    )
                }
                if (label != null) {
                    Text(
                        text = label,
                        style = if (compact) tokens.typography.styles.body else tokens.typography.styles.label,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun buttonColors(
    variant: AppButtonVariant,
    enabled: Boolean,
    tokens: io.saaaveit.app.ui.theme.SaaaveitThemeTokens,
): Triple<Color, Color, Color?> =
    when {
        !enabled -> Triple(tokens.colors.surfaceAlt, tokens.colors.textMuted, null)
        variant == AppButtonVariant.PRIMARY ->
            Triple(
                Color(tokens.accents.accent.toInt()),
                Color(tokens.accents.accentInk.toInt()),
                null,
            )
        variant == AppButtonVariant.DANGER ->
            Triple(
                tokens.colors.error,
                tokens.colors.statusOnFill,
                null,
            )
        variant == AppButtonVariant.GHOST ->
            Triple(
                Color.Transparent,
                tokens.colors.text,
                null,
            )
        variant == AppButtonVariant.LINK ->
            Triple(
                Color.Transparent,
                Color(tokens.accents.accentOnTint.toInt()),
                null,
            )
        else -> Triple(tokens.colors.surfaceRaised, tokens.colors.text, tokens.colors.border)
    }

/** Isolated so call sites read clearly; scales around the centre by default. */
private fun Modifier.graphicsLayerCompat(scale: Float): Modifier =
    this.then(
        graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
    )
