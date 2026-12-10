package io.saaaveit.app.ui.components
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.saaaveit.app.ui.theme.LocalSaaaveitTokens

/** Shimmer bar sized to the real content it stands in for — no layout jump. */
@Composable
fun SkeletonBar(
    width: Dp,
    height: Dp = 12.dp,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalSaaaveitTokens.current
    val infinite = rememberInfiniteTransition("skeletonShimmer")
    val shift by infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec =
            infiniteRepeatable(
                animation =
                    tween(
                        durationMillis = if (tokens.reducedMotion) Int.MAX_VALUE else tokens.motion.sweep,
                        easing = LinearEasing,
                    ),
                repeatMode = RepeatMode.Restart,
            ),
        label = "skeletonShimmer",
    )
    val shape = RoundedCornerShape(tokens.radii.xs)
    Box(
        modifier =
            modifier
                .size(width, height)
                .testTag(ComponentTags.SKELETON)
                .semantics { contentDescription = "Loading" }
                .drawBehind {
                    drawRoundRect(
                        color = tokens.colors.surfaceAlt,
                        size = Size(size.width, size.height),
                        cornerRadius = CornerRadius(tokens.radii.xs.toPx()),
                    )
                    if (!tokens.reducedMotion) {
                        val x = shift * size.width
                        drawRect(
                            brush =
                                Brush.linearGradient(
                                    colors =
                                        listOf(
                                            Color.Transparent,
                                            tokens.colors.surfaceRaised,
                                            Color.Transparent,
                                        ),
                                    start = Offset(x, 0f),
                                    end = Offset(x + size.width * 0.45f, 0f),
                                ),
                            size = Size(size.width * 0.45f, size.height),
                        )
                    }
                },
    )
}

/** Hero placeholder: 16:9 thumb + two bars, at the real hero geometry. */
@Composable
fun SkeletonHero(modifier: Modifier = Modifier) {
    val tokens = LocalSaaaveitTokens.current
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(tokens.spacing.md)) {
        SkeletonBar(width = 160.dp, height = 90.dp)
        Column(verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)) {
            SkeletonBar(width = 200.dp, height = tokens.spacing.lg)
            SkeletonBar(width = 140.dp)
        }
    }
}

/** Four-row format-table placeholder by default (desktop §5.2). */
@Composable
fun SkeletonRows(
    count: Int = 4,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalSaaaveitTokens.current
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)) {
        repeat(count) {
            Row(horizontalArrangement = Arrangement.spacedBy(tokens.spacing.md)) {
                SkeletonBar(width = 72.dp)
                SkeletonBar(width = 88.dp)
                SkeletonBar(width = 120.dp)
                Spacer(Modifier.width(tokens.spacing.xs))
                SkeletonBar(width = 56.dp)
            }
        }
        Spacer(Modifier.height(tokens.spacing.xs))
    }
}
