package io.saaaveit.app.ui.components
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import io.saaaveit.app.ui.theme.LocalSaaaveitTokens
import io.saaaveit.app.ui.theme.Tokens

/**
 * Download progress. Determinate fill is clamped to 99 % while busy so a live
 * download never reads as complete; preparing/merging uses a 28 %-wide
 * indeterminate sweep. Both the 200 ms ease and the 1.1 s loop collapse to
 * static values under reduced motion.
 */
@Composable
fun ProgressBar(
    modifier: Modifier = Modifier,
    percent: Int = 0,
    busy: Boolean = false,
    indeterminate: Boolean = false,
    tone: Tokens.SemanticTone? = null,
    stageText: String? = null,
    showPercent: Boolean = true,
) {
    val tokens = LocalSaaaveitTokens.current
    val trackColor = tokens.colors.inset
    val fillColor =
        tone?.let { tokens.tones.resolve(it).color }
            ?: Color(tokens.accents.accent.toInt())
    val target = if (indeterminate) 0f else (cappedPercent(percent, busy).toFloat() / 100f)
    val fraction by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = if (tokens.reducedMotion) 0 else tokens.motion.bar),
        label = "progressFill",
    )

    val infinite = rememberInfiniteTransition("progressSweep")
    val sweep by infinite.animateFloat(
        initialValue = -0.3f,
        targetValue = 1f,
        animationSpec =
            infiniteRepeatable(
                animation =
                    tween(
                        // No sweep at all under reduced motion: park the transition on its
                        // initial value rather than spinning a zero-duration loop.
                        durationMillis = if (tokens.reducedMotion) Int.MAX_VALUE else tokens.motion.sweep,
                        easing = LinearEasing,
                    ),
                repeatMode = RepeatMode.Restart,
            ),
        label = "progressSweep",
    )
    val sweepPosition = if (tokens.reducedMotion) 0.35f else sweep
    val percentText = if (indeterminate) "…" else "${cappedPercent(percent, busy)}%"

    Column(modifier = modifier) {
        Spacer(Modifier.height(tokens.spacing.xs))
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(tokens.spacing.sm)
                    .testTag(ComponentTags.PROGRESS)
                    .semantics(mergeDescendants = true) {
                        contentDescription = stageText ?: "Progress $percentText"
                        progressBarRangeInfo =
                            ProgressBarRangeInfo(
                                current = if (indeterminate) 0f else target,
                                range = 0f..1f,
                            )
                    }
                    .drawBehind {
                        val corner = CornerRadius(size.height / 2f)
                        drawRoundRect(color = trackColor, cornerRadius = corner)
                        if (indeterminate) {
                            val highlight = fillColor.copy(alpha = 0.30f)
                            val width = size.width * 0.28f
                            val left = (sweepPosition * size.width).coerceIn(0f, size.width - width)
                            drawRoundRect(
                                color = highlight,
                                topLeft = Offset(left, 0f),
                                size = Size(width, size.height),
                                cornerRadius = corner,
                            )
                        } else {
                            val width = size.width * fraction
                            if (width > 0f) {
                                drawRoundRect(
                                    color = fillColor,
                                    size = Size(width, size.height),
                                    cornerRadius = corner,
                                )
                            }
                        }
                    },
        ) {}
        if (stageText != null || showPercent) {
            Spacer(Modifier.height(tokens.spacing.xs))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (stageText != null) {
                    Text(
                        text = stageText,
                        style = tokens.typography.styles.body,
                        color = tokens.colors.textDim,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (showPercent) {
                    Text(
                        text = percentText,
                        style = tokens.typography.styles.percent,
                        color = tokens.colors.textDim,
                    )
                }
            }
        }
    }
}

/** Busy downloads never read as complete; idle ones may reach 100 %. */
internal fun cappedPercent(
    percent: Int,
    busy: Boolean,
): Int = percent.coerceIn(0, if (busy) 99 else 100)
