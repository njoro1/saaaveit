package io.saaaveit.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.saaaveit.app.ui.theme.LocalSaaaveitTokens
import io.saaaveit.app.ui.theme.Tokens

/**
 * The app's one status language: shape + word + colour, greyscale-safe.
 * Frozen vocabulary lives in [Tokens.StatusMarkState]; `na` is a CLOSED muted
 * ring with a dash and `unchecked` is an OPEN ring — never collapse them.
 */
@Composable
fun StatusMark(
    state: Tokens.StatusMarkState,
    modifier: Modifier = Modifier,
    showWord: Boolean = true,
    compact: Boolean = false,
) {
    val tokens = LocalSaaaveitTokens.current
    val tone = tokens.tones.resolve(state.tone)
    val markSize = if (compact) 16.dp else 20.dp
    val glyphColor = if (state.showRing) tone.color else tokens.colors.statusOnFill
    Row(
        modifier =
            modifier
                .testTag(ComponentTags.STATUS)
                .semantics(mergeDescendants = true) {
                    contentDescription = "Status: ${state.word}"
                },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(markSize), contentAlignment = Alignment.Center) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val r = size.minDimension / 2f
                            val center = Offset(size.width / 2f, size.height / 2f)
                            when (state) {
                                Tokens.StatusMarkState.OK,
                                Tokens.StatusMarkState.ERROR,
                                -> drawCircle(color = tone.color, radius = r)

                                Tokens.StatusMarkState.TODO ->
                                    drawPath(
                                        path =
                                            Path().apply {
                                                moveTo(center.x, center.y - r)
                                                lineTo(center.x + r * 0.92f, center.y + r * 0.7f)
                                                lineTo(center.x - r * 0.92f, center.y + r * 0.7f)
                                                close()
                                            },
                                        color = tone.color,
                                    )

                                Tokens.StatusMarkState.NA ->
                                    drawCircle(
                                        color = tone.color,
                                        radius = r * 0.85f,
                                        style = Stroke(width = 2.dp.toPx()),
                                    )

                                Tokens.StatusMarkState.UNCHECKED ->
                                    drawArc(
                                        color = tone.color,
                                        startAngle = 45f,
                                        sweepAngle = 270f,
                                        useCenter = false,
                                        style = Stroke(width = 2.dp.toPx()),
                                    )
                            }
                        },
            )
            Text(
                text = state.glyph,
                style = if (compact) tokens.typography.styles.tiny else tokens.typography.styles.small,
                color = glyphColor,
                textAlign = TextAlign.Center,
            )
        }
        if (showWord) {
            Spacer(Modifier.width(tokens.spacing.xs))
            Text(
                text = state.word,
                style = if (compact) tokens.typography.styles.tiny else tokens.typography.styles.small,
                color = tone.color,
                maxLines = 1,
            )
        }
    }
}
