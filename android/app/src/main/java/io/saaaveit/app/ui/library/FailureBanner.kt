package io.saaaveit.app.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.saaaveit.app.navigation.FailureBannerUi
import io.saaaveit.app.ui.theme.Tokens

/**
 * The structured failure banner (v1 decision, plan Â§8.3 / inventory Â§11).
 *
 * `code` is a classification on [FailureBannerUi], never the whole message: the
 * banner always shows a title, a detail line and a remediation line. Status is
 * shape (error glyph + border) + word + colour, so it survives greyscale. The
 * tint is a container colour and all text uses `onSurface`/`onSurfaceVariant` â€”
 * raw accent is never used as plain text on a tint (plan Â§8.5 / F7).
 */
@Composable
fun FailureBanner(
    banner: FailureBannerUi,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false,
    onRetry: () -> Unit = {},
    onViewLog: () -> Unit = {},
    onDismiss: () -> Unit = {},
) {
    val content: @Composable () -> Unit = {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = RoundedCornerShape(Tokens.Radii.md.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.error, RoundedCornerShape(Tokens.Radii.md.dp)),
        ) {
            Column(
                modifier = Modifier.padding(Tokens.Spacing.md.dp),
                verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.xs.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Surface(
                        color = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                        shape = CircleShape,
                        modifier =
                            Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .semantics { contentDescription = "Error: ${banner.code.name}" },
                    ) {
                        Text(
                            text = "!",
                            fontSize = Tokens.Type.body.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Spacer(Modifier.width(Tokens.Spacing.sm.dp))
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            text = banner.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("download.failureTitle"),
                        )
                        if (banner.detail.isNotEmpty()) {
                            Text(
                                text = banner.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 3,
                                modifier = Modifier.testTag("download.failureDetail"),
                            )
                        }
                        if (banner.remediation.isNotEmpty()) {
                            Text(
                                text = banner.remediation,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("download.failureRemedy"),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm.dp),
                ) {
                    Button(
                        shape = RoundedCornerShape(Tokens.Radii.md.dp),
                        onClick = onRetry,
                        modifier =
                            Modifier
                                .heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp)
                                .testTag("download.failureRetry"),
                    ) { Text("Retry") }
                    TextButton(
                        shape = RoundedCornerShape(Tokens.Radii.md.dp),
                        onClick = onViewLog,
                        modifier =
                            Modifier
                                .heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp)
                                .testTag("download.failureLog"),
                    ) { Text("View log") }
                    TextButton(
                        shape = RoundedCornerShape(Tokens.Radii.md.dp),
                        onClick = onDismiss,
                        modifier =
                            Modifier
                                .heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp)
                                .testTag("download.failureDismiss"),
                    ) { Text("Dismiss") }
                }
            }
        }
    }
    if (reducedMotion) {
        if (banner.active) {
            androidx.compose.foundation.layout.Box(modifier = modifier.testTag("download.failureBanner")) {
                content()
            }
        }
    } else {
        AnimatedVisibility(
            visible = banner.active,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = modifier.testTag("download.failureBanner"),
        ) {
            content()
        }
    }
}
