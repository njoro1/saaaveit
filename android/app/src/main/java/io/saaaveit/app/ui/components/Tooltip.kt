@file:OptIn(ExperimentalFoundationApi::class)

package io.saaaveit.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import io.saaaveit.app.ui.theme.LocalSaaaveitTokens
import io.saaaveit.app.ui.theme.Tokens
import kotlinx.coroutines.delay

/**
 * Delayed tooltip (desktop §9: 400–500 ms, default [Tokens.Accessibility]
 * value). Hover reveals it after the delay; touch uses long-press. Tooltips
 * never carry an icon-only button's name — callers still set a
 * `contentDescription`.
 */
@Composable
fun AppTooltip(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    delayMillis: Int = Tokens.Accessibility.tooltipDelayMs,
    content: @Composable () -> Unit,
) {
    val tokens = LocalSaaaveitTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    var longPressed by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(hovered, longPressed, enabled, text) {
        if (!enabled || !(hovered || longPressed)) {
            visible = false
            return@LaunchedEffect
        }
        delay(delayMillis.toLong())
        visible = true
    }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = tokens.motion.fade),
        label = "tooltipFade",
    )

    Box(
        modifier =
            modifier
                .hoverable(interactionSource)
                .pointerInput(text) {
                    detectTapGestures(
                        onLongPress = { longPressed = true },
                        onTap = { longPressed = false },
                    )
                },
    ) {
        content()
        if (visible) {
            Popup(
                alignment = Alignment.BottomCenter,
                offset = IntOffset(0, tokens.spacing.xs.value.toInt()),
            ) {
                Box(
                    modifier =
                        Modifier
                            .testTag(ComponentTags.TOOLTIP)
                            .graphicsLayer { this.alpha = alpha }
                            .background(
                                color = tokens.colors.surfaceRaised,
                                shape = RoundedCornerShape(tokens.radii.sm),
                            )
                            .padding(horizontal = tokens.spacing.sm, vertical = tokens.spacing.xs),
                ) {
                    Text(
                        text = text,
                        style = tokens.typography.styles.small,
                        color = tokens.colors.text,
                    )
                }
            }
        }
    }
}
