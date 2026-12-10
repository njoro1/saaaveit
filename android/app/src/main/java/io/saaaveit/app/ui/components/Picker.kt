@file:OptIn(ExperimentalMaterial3Api::class)

package io.saaaveit.app.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.saaaveit.app.ui.theme.LocalSaaaveitTokens

/**
 * Exposed-dropdown wrapper for the desktop "BoundComboBox" invariant: one
 * composable owns the selected value for a concept, so a picker and a table
 * cannot disagree about it. Pass the SAME state from Routes.DownloadUiState
 * (`selectedCodec`, `selectedResolution`, `selectedTrackId`) to every editor of
 * that concept.
 */
@Composable
fun <T> AppPicker(
    label: String,
    options: List<T>,
    selected: T?,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String = "",
    optionLabel: (T) -> String = { it.toString() },
) {
    val tokens = LocalSaaaveitTokens.current
    var expanded by remember { mutableStateOf(false) }
    val value = selected?.let(optionLabel) ?: placeholder

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { next -> if (enabled) expanded = next },
        modifier = modifier.testTag(ComponentTags.PICKER),
    ) {
        TextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            textStyle = tokens.typography.styles.body,
            colors =
                ExposedDropdownMenuDefaults.textFieldColors(
                    focusedTextColor = tokens.colors.text,
                    unfocusedTextColor = tokens.colors.text,
                    disabledTextColor = tokens.colors.textMuted,
                    focusedContainerColor = tokens.colors.surfaceRaised,
                    unfocusedContainerColor = tokens.colors.surfaceAlt,
                    disabledContainerColor = tokens.colors.surfaceAlt,
                    cursorColor = tokens.colors.text,
                    focusedIndicatorColor = tokens.colors.borderStrong,
                    unfocusedIndicatorColor = tokens.colors.border,
                    focusedLabelColor = tokens.colors.textDim,
                    unfocusedLabelColor = tokens.colors.textMuted,
                ),
            modifier =
                Modifier
                    .menuAnchor()
                    .fillMaxWidth()
                    .height(tokens.dimensions.selectHeight)
                    .semantics { contentDescription = "$label: $value" },
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option), style = tokens.typography.styles.body) },
                    onClick = {
                        onSelected(option)
                        expanded = false
                    },
                )
            }
        }
    }
}
