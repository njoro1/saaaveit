package io.saaaveit.app.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import io.saaaveit.app.ui.theme.LocalSaaaveitTokens

/** Compact field with a floating label; Enter commits through [onCommit]. */
@Composable
fun CompactTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    onCommit: () -> Unit = {},
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    monospaced: Boolean = false,
    leadingIcon: ImageVector? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val tokens = LocalSaaaveitTokens.current
    TextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        isError = isError,
        singleLine = true,
        label = { Text(label) },
        leadingIcon =
            leadingIcon?.let {
                { Icon(it, contentDescription = null, modifier = Modifier.size(tokens.spacing.lg)) }
            },
        trailingIcon = trailingIcon,
        supportingText = supportingText?.let { { Text(it, style = tokens.typography.styles.tiny) } },
        textStyle = if (monospaced) tokens.typography.styles.path else tokens.typography.styles.body,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onCommit() }),
        colors =
            TextFieldDefaults.colors(
                focusedTextColor = tokens.colors.text,
                unfocusedTextColor = tokens.colors.text,
                disabledTextColor = tokens.colors.textMuted,
                focusedContainerColor = tokens.colors.fieldSecretBackground,
                unfocusedContainerColor = tokens.colors.surfaceAlt,
                disabledContainerColor = tokens.colors.surfaceAlt,
                cursorColor = tokens.colors.text,
                focusedIndicatorColor = tokens.colors.borderStrong,
                unfocusedIndicatorColor = tokens.colors.border,
                focusedLabelColor = tokens.colors.textDim,
                unfocusedLabelColor = tokens.colors.textMuted,
                errorTextColor = tokens.colors.error,
                errorContainerColor = tokens.colors.errorTint,
                errorIndicatorColor = tokens.colors.error,
            ),
        modifier =
            modifier
                .fillMaxWidth()
                .height(tokens.dimensions.inputHeight)
                .testTag(ComponentTags.TEXT_FIELD)
                .semantics { contentDescription = label },
    )
}
