package io.saaaveit.app.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import io.saaaveit.app.domain.model.DefaultSubtitleMode
import io.saaaveit.app.navigation.EnvironmentRowUi
import io.saaaveit.app.navigation.ReadinessRowUi
import io.saaaveit.app.navigation.SettingsUiState
import io.saaaveit.app.ui.download.DownloadFormatting
import io.saaaveit.app.ui.theme.Tokens
import io.saaaveit.app.util.FilenameTemplate

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val folderPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) viewModel.onFolderPicked(uri.toString())
        }
    SettingsContent(
        state = state,
        onThemeChange = viewModel::setTheme,
        onAccentChange = viewModel::setAccent,
        onComfortableChange = viewModel::setComfortable,
        onReducedMotionChange = viewModel::setReducedMotion,
        onPickFolder = { folderPicker.launch(state.downloadTreeUri.takeIf { it.isNotBlank() }?.let(Uri::parse)) },
        onTemplateChange = viewModel::setFilenameTemplate,
        onDefaultSubtitleChange = viewModel::setDefaultSubtitleMode,
        onSubtitlesEnabledChange = viewModel::setSubtitlesEnabled,
        onOpenFolder = viewModel::openDownloadFolder,
        onRefreshDiagnostics = viewModel::refreshDiagnostics,
        onExportLog = viewModel::exportLog,
        onResetConfirmationChange = viewModel::onResetConfirmationChange,
        onSubmitReset = viewModel::submitResetConfirmation,
        onClearSettings = viewModel::clearStoredSettings,
        onDismissStatus = viewModel::dismissStatus,
        modifier = modifier,
    )
}

@Composable
@Suppress("LongParameterList", "LongMethod", "FunctionNaming", "UnusedParameter")
fun SettingsContent(
    state: SettingsUiState,
    onThemeChange: (AppTheme) -> Unit,
    onAccentChange: (AccentName) -> Unit,
    onComfortableChange: (Boolean) -> Unit,
    onReducedMotionChange: (Boolean) -> Unit,
    onPickFolder: () -> Unit,
    onTemplateChange: (String) -> Unit,
    onDefaultSubtitleChange: (DefaultSubtitleMode) -> Unit,
    onOpenFolder: () -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onExportLog: () -> Unit,
    onResetConfirmationChange: (String) -> Unit,
    onSubmitReset: () -> Unit,
    onClearSettings: () -> Unit,
    onDismissStatus: () -> Unit,
    onSubtitlesEnabledChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val isDark = state.theme == AppTheme.DARK
    var logVisible by remember { mutableStateOf(false) }
    var advancedOpen by rememberSaveable { mutableStateOf(false) }
    val settingsScrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(settingsScrollState)
                .testTag("settingsPage")
                .padding(horizontal = Tokens.Spacing.lg.dp, vertical = Tokens.Spacing.md.dp),
        verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.md.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)
        if (state.statusMessage.isNotEmpty()) {
            Text(
                text = state.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier =
                    Modifier
                        .semantics { contentDescription = "Status: ${state.statusMessage}" }
                        .testTag("settings.status"),
            )
        }

        SettingsCard("Appearance") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm.dp),
            ) {
                SegmentButton("Dark", isDark, "settings.theme.dark", { onThemeChange(AppTheme.DARK) }, Modifier.weight(1f))
                SegmentButton("Light", !isDark, "settings.theme.light", { onThemeChange(AppTheme.LIGHT) }, Modifier.weight(1f))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm.dp),
                modifier = Modifier.testTag("settings.accentPicker"),
            ) {
                AccentName.entries.forEach { accent ->
                    AccentSwatch(
                        modifier = Modifier.weight(1f),
                        accent = accent,
                        isDark = isDark,
                        selected = state.accent == accent,
                        onSelect = { onAccentChange(accent) },
                    )
                }
            }
            // Comfortable spacing uses the standard scale and reduced motion
            // follows the system animator setting (see ShellViewModel).
        }

        SettingsCard("Downloads") {
            val folderLabel = DownloadFormatting.folderDisplayName(state.downloadTreeUri)
            Text(folderLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(
                shape = RoundedCornerShape(Tokens.Radii.md.dp),
                onClick = onPickFolder,
                modifier = Modifier.fillMaxWidth().heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp).testTag("settings.saveFolder"),
            ) { Text(if (state.downloadTreeUri.isBlank()) "Choose folder" else "Change folder") }
            OutlinedTextField(
                value = state.filenameTemplate,
                onValueChange = onTemplateChange,
                singleLine = true,
                label = { Text("Filename template") },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxWidth().testTag("settings.filenameTemplate"),
            )
            Text(
                "e.g. ${FilenameTemplate.preview(state.filenameTemplate)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.testTag("settings.templatePreview"),
            )
            SwitchRow(
                "Download subtitles",
                state.subtitlesEnabled,
                "settings.subtitlesEnabled",
                onSubtitlesEnabledChange,
            )
            if (state.subtitlesEnabled) {
                SubtitleModePicker(mode = state.defaultSubtitleMode, onSelect = onDefaultSubtitleChange)
            }
        }

        SettingsCard("Advanced") {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp)
                        .clickable { advancedOpen = !advancedOpen }
                        .semantics {
                            contentDescription =
                                if (advancedOpen) "Hide advanced settings" else "Show advanced settings"
                        }
                        .testTag("settings.advancedToggle"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Diagnostics and log", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Icon(
                    imageVector =
                        if (advancedOpen) {
                            Icons.Filled.KeyboardArrowDown
                        } else {
                            Icons.AutoMirrored.Filled.KeyboardArrowRight
                        },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (advancedOpen) {
        SettingsCard("Diagnostics") {
            ReadinessList(state.readiness, isDark)
            Text(
                text = state.readinessScore,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("settings.readinessScore"),
            )
            state.environment.forEach { EnvironmentFact(it) }
            Column(verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    shape = RoundedCornerShape(Tokens.Radii.md.dp),
                    onClick = onOpenFolder,
                    modifier = Modifier.fillMaxWidth().heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp).testTag("settings.openFolder"),
                ) { Text("Open download folder") }
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        shape = RoundedCornerShape(Tokens.Radii.md.dp),
                        onClick = onExportLog,
                        modifier = Modifier.weight(1f).heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp).testTag("settings.exportLog"),
                    ) { Text("Export log") }
                    OutlinedButton(
                        shape = RoundedCornerShape(Tokens.Radii.md.dp),
                        onClick = {
                            logVisible = !logVisible
                            if (logVisible) onRefreshDiagnostics()
                        },
                        modifier = Modifier.weight(1f).heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp).testTag("settings.viewLog"),
                    ) { Text(if (logVisible) "Hide log" else "View log") }
                }
            }
            if (logVisible) {
                Text(
                    text =
                        "${state.logErrorCount} ${if (state.logErrorCount == 1) "error" else "errors"} · " +
                            "${state.logWarnCount} ${if (state.logWarnCount == 1) "warning" else "warnings"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(Tokens.Radii.sm.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = state.logText,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(Tokens.Spacing.sm.dp).testTag("settings.logText"),
                    )
                }
            }
        }

        DangerZoneCard(
            confirmation = state.resetConfirmation,
            armed = state.canClearSettings,
            onConfirmationChange = onResetConfirmationChange,
            onSubmit = onSubmitReset,
            onClear = onClearSettings,
        )
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(Tokens.Radii.card.dp),
        modifier = Modifier.fillMaxWidth().testTag("settings.card.$title"),
    ) {
        Column(
            modifier = Modifier.padding(Tokens.Spacing.lg.dp),
            verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun SegmentButton(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        shape = RoundedCornerShape(Tokens.Radii.md.dp),
        onClick = onClick,
        colors =
            ButtonDefaults.outlinedButtonColors(
                containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        modifier =
            modifier
                .heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp)
                .semantics {
                    role = Role.RadioButton
                    contentDescription = "$label theme"
                    this.selected = selected
                }.testTag(tag),
    ) { Text(label) }
}

@Composable
@Suppress("FunctionNaming")
private fun AccentSwatch(
    accent: AccentName,
    modifier: Modifier = Modifier,
    isDark: Boolean,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val tokens = Tokens.Accents.resolve(accent, isDark)
    val label = accent.name.lowercase().replaceFirstChar { it.uppercase() }
    Box(
        modifier =
            modifier
                .height(Tokens.Accessibility.minTouchTargetDp.dp)
                .selectable(
                    selected = selected,
                    interactionSource = interaction,
                    indication = null,
                    role = Role.RadioButton,
                    onClick = onSelect,
                ).semantics { contentDescription = "$label accent" }
                .testTag("settings.accent.${accent.wireValue}"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color(tokens.accent))
                .border(
                    width = if (focused || selected) 2.dp else 0.dp,
                    color = if (focused) Color(tokens.accentLine) else MaterialTheme.colorScheme.onSurface,
                    shape = CircleShape,
                ),
        )
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors =
                SwitchDefaults.colors(
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                    uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                ),
            modifier = Modifier.semantics { contentDescription = label }.testTag(tag),
        )
    }
}

private val SUBTITLE_LABELS =
    listOf(
        DefaultSubtitleMode.NONE to "None",
        DefaultSubtitleMode.ORIGINAL to "Original",
        DefaultSubtitleMode.MANUAL to "First manual",
        DefaultSubtitleMode.AUTO to "First auto",
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubtitleModePicker(mode: DefaultSubtitleMode, onSelect: (DefaultSubtitleMode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
        OutlinedTextField(
            value = SUBTITLE_LABELS.first { it.first == mode }.second,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text("Default subtitle") },
            modifier = Modifier.menuAnchor().fillMaxWidth().testTag("settings.defaultSubtitleTrack"),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SUBTITLE_LABELS.forEach { (value, label) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { expanded = false; onSelect(value) })
            }
        }
    }
}

@Composable
private fun ReadinessList(rows: List<ReadinessRowUi>, isDark: Boolean) {
    rows.forEach { row ->
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = Tokens.Spacing.xs.dp)
                    .semantics { contentDescription = "${row.label}: ${row.state.word}" }
                    .testTag("settings.readiness.${row.id}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusMark(row, isDark)
            Spacer(Modifier.width(Tokens.Spacing.sm.dp))
            Column(Modifier.weight(1f)) {
                Text(row.label, style = MaterialTheme.typography.bodyMedium)
                if (row.detail.isNotEmpty()) {
                    Text(
                        row.detail,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = if (row.id == "output") FontFamily.Monospace else FontFamily.Default,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            if (row.state == Tokens.StatusMarkState.NA) {
                Text("n/a", style = MaterialTheme.typography.bodySmall)
            } else if (row.state == Tokens.StatusMarkState.UNCHECKED) {
                Text("not checked", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun StatusMark(row: ReadinessRowUi, isDark: Boolean) {
    val color = toneColor(row.state.tone, isDark)
    Box(
        modifier =
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(if (row.state.showRing) Color.Transparent else color)
                .border(2.dp, if (row.state.showRing) color else Color.Transparent, CircleShape)
                .semantics { contentDescription = row.state.word },
        contentAlignment = Alignment.Center,
    ) {
        if (!row.state.closedRing || row.state == Tokens.StatusMarkState.NA) {
            Text(
                text = row.state.glyph,
                style = MaterialTheme.typography.labelSmall,
                color = if (row.state.showRing) color else MaterialTheme.colorScheme.surface,
            )
        }
    }
}

@Composable
private fun toneColor(tone: Tokens.SemanticTone, isDark: Boolean): Color =
    when (tone) {
        Tokens.SemanticTone.OK -> Color(if (isDark) Tokens.Dark.success else Tokens.Light.success)
        Tokens.SemanticTone.WARN -> Color(if (isDark) Tokens.Dark.warning else Tokens.Light.warning)
        Tokens.SemanticTone.ERR -> Color(if (isDark) Tokens.Dark.error else Tokens.Light.error)
        Tokens.SemanticTone.INFO -> Color(if (isDark) Tokens.Dark.info else Tokens.Light.info)
        Tokens.SemanticTone.ACC -> MaterialTheme.colorScheme.primary
        Tokens.SemanticTone.MUTED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

@Composable
private fun EnvironmentFact(row: EnvironmentRowUi) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(row.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            row.value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.testTag("settings.environment.${row.label}"),
        )
    }
}

@Composable
private fun DangerZoneCard(
    confirmation: String,
    armed: Boolean,
    onConfirmationChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
        shape = RoundedCornerShape(Tokens.Radii.card.dp),
        modifier = Modifier.fillMaxWidth().testTag("settings.dangerZone"),
    ) {
        Column(
            modifier = Modifier.padding(Tokens.Spacing.lg.dp),
            verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm.dp),
        ) {
            Text("Danger zone", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
            OutlinedTextField(
                value = confirmation,
                onValueChange = onConfirmationChange,
                singleLine = true,
                label = { Text("Type RESET") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                modifier = Modifier.fillMaxWidth().testTag("settings.resetConfirmation"),
            )
            Button(
                shape = RoundedCornerShape(Tokens.Radii.md.dp),
                onClick = onClear,
                enabled = armed,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                modifier = Modifier.fillMaxWidth().heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp).testTag("settings.clearSettings"),
            ) { Text("Clear settings") }
        }
    }
}
