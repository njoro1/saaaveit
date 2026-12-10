package io.saaaveit.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.saaaveit.app.ui.theme.LocalSaaaveitTokens

/**
 * The only zero-data pattern in the app. A prompt replaces disabled machinery;
 * at most one action is offered.
 */
@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = SaaaveitIcons.File,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    val tokens = LocalSaaaveitTokens.current
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .testTag(ComponentTags.EMPTY_STATE)
                .semantics { contentDescription = "$title. $body" }
                .padding(vertical = tokens.spacing.xxl, horizontal = tokens.spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tokens.colors.textMuted,
            modifier = Modifier.size(48.dp),
        )
        Text(text = title, style = tokens.typography.styles.title, color = tokens.colors.text)
        Text(text = body, style = tokens.typography.styles.body, color = tokens.colors.textDim)
        if (actionLabel != null) {
            AppButton(label = actionLabel, onClick = onAction, variant = AppButtonVariant.PRIMARY)
        }
    }
}
