package io.saaaveit.app.ui.components
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.saaaveit.app.ui.theme.LocalSaaaveitTokens

/**
 * Level-3 overlay: stacked translucent rectangles at the overlay opacity, no
 * blur. Destructive confirmations have NO default button — focus starts on
 * Cancel, and callers gate the danger button on a typed word (Settings) or a
 * named action (Library), never Enter.
 */
@Composable
fun AppDialog(
    title: String,
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    confirmLabel: String? = null,
    onConfirm: (() -> Unit)? = null,
    dismissLabel: String = "Cancel",
    destructive: Boolean = false,
) {
    val tokens = LocalSaaaveitTokens.current
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(destructive) {
        if (destructive) cancelFocus.requestFocus()
    }

    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier =
                modifier
                    .fillMaxWidth()
                    .padding(tokens.spacing.lg)
                    .drawBehind {
                        val color = tokens.colors.shadowColor.copy(alpha = tokens.colors.shadowOpacityOverlay)
                        val corner = CornerRadius(tokens.radii.dialog.toPx())
                        for (layer in 3 downTo 1) {
                            val dy = (layer * 3).dp.toPx()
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
                shape = RoundedCornerShape(tokens.radii.dialog),
                color = tokens.colors.surface,
                contentColor = tokens.colors.text,
                border = BorderStroke(1.dp, tokens.colors.borderStrong),
                shadowElevation = 0.dp,
                tonalElevation = 0.dp,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag(ComponentTags.DIALOG)
                        .semantics { contentDescription = "$title. $text" },
            ) {
                Column(modifier = Modifier.padding(tokens.spacing.xl)) {
                    Text(text = title, style = tokens.typography.styles.h2, color = tokens.colors.text)
                    Spacer(Modifier.height(tokens.spacing.sm))
                    Text(text = text, style = tokens.typography.styles.body, color = tokens.colors.textDim)
                    Spacer(Modifier.height(tokens.spacing.xl))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .focusRequester(cancelFocus)
                                    .focusable(enabled = destructive),
                        ) {
                            AppButton(label = dismissLabel, onClick = onDismiss, variant = AppButtonVariant.GHOST)
                        }
                        if (confirmLabel != null && onConfirm != null) {
                            Spacer(Modifier.width(tokens.spacing.sm))
                            AppButton(
                                label = confirmLabel,
                                onClick = onConfirm,
                                variant = if (destructive) AppButtonVariant.DANGER else AppButtonVariant.PRIMARY,
                            )
                        }
                    }
                }
            }
        }
    }
}
