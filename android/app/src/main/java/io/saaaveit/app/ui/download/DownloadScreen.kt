package io.saaaveit.app.ui.download

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.data.repository.PreferencesRepository
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.FormatOption
import io.saaaveit.app.domain.model.InspectionResult
import io.saaaveit.app.domain.model.LegOutcome
import io.saaaveit.app.domain.model.SubtitleKind
import io.saaaveit.app.engine.MediaEngine
import io.saaaveit.app.navigation.DownloadPrimaryAction
import io.saaaveit.app.navigation.DownloadUiState
import io.saaaveit.app.ui.components.SaaaveitIcons
import io.saaaveit.app.ui.theme.Tokens
import kotlinx.coroutines.flow.first
import java.io.File

private val CARD_GAP = 12.dp
private const val HERO_ASPECT_RATIO = 16f / 9f
private val HERO_THUMB_WIDTH = 132.dp

@Composable
@Suppress("UNUSED_PARAMETER", "LongParameterList", "FunctionNaming")
fun DownloadRoute(
    engine: MediaEngine,
    preferences: PreferencesRepository,
    jobs: DownloadRepository,
    modifier: Modifier = Modifier,
    controller: DownloadJobController = RepositoryDownloadJobController(jobs),
    thumbnailPath: String = "",
    onPickFolder: () -> Unit = {},
    onOpenFolder: () -> Unit = {},
    onOpenFile: (String) -> Unit = {},
    pendingUrl: String = "",
    pendingTrackLabel: String = "",
    pendingSubtitleOnly: Boolean = false,
    pendingAutoDownload: Boolean = false,
    onPendingHandled: () -> Unit = {},
) {
    val viewModel: DownloadViewModel = hiltViewModel<HiltDownloadViewModel>()
    val context = LocalContext.current
    val folderPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            val treeUri = uri ?: return@rememberLauncherForActivityResult
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            viewModel.onFolderPicked(treeUri.toString())
        }
    DownloadRouteContent(
        viewModel = viewModel,
        modifier = modifier,
        thumbnailPath = thumbnailPath,
        onPickFolder = {
            folderPicker.launch(viewModel.state.value.saveTreeUri.takeIf { it.isNotBlank() }?.let(Uri::parse))
        },
        onOpenFolder = onOpenFolder,
        onOpenFile = onOpenFile,
        pendingUrl = pendingUrl,
        pendingTrackLabel = pendingTrackLabel,
        pendingSubtitleOnly = pendingSubtitleOnly,
        pendingAutoDownload = pendingAutoDownload,
        onPendingHandled = onPendingHandled,
    )
}

@Composable
@Suppress("LongParameterList", "FunctionNaming")
fun DownloadRouteWithViewModel(
    viewModel: DownloadViewModel,
    modifier: Modifier = Modifier,
    thumbnailPath: String = "",
    onPickFolder: () -> Unit = {},
    onOpenFolder: () -> Unit = {},
    onOpenFile: (String) -> Unit = {},
    pendingUrl: String = "",
    pendingTrackLabel: String = "",
    pendingSubtitleOnly: Boolean = false,
    pendingAutoDownload: Boolean = false,
    onPendingHandled: () -> Unit = {},
) {
    DownloadRouteContent(
        viewModel = viewModel,
        modifier = modifier,
        thumbnailPath = thumbnailPath,
        onPickFolder = onPickFolder,
        onOpenFolder = onOpenFolder,
        onOpenFile = onOpenFile,
        pendingUrl = pendingUrl,
        pendingTrackLabel = pendingTrackLabel,
        pendingSubtitleOnly = pendingSubtitleOnly,
        pendingAutoDownload = pendingAutoDownload,
        onPendingHandled = onPendingHandled,
    )
}

@Composable
@Suppress("LongParameterList", "FunctionNaming")
private fun DownloadRouteContent(
    viewModel: DownloadViewModel,
    modifier: Modifier,
    thumbnailPath: String,
    onPickFolder: () -> Unit,
    onOpenFolder: () -> Unit,
    onOpenFile: (String) -> Unit,
    pendingUrl: String,
    pendingTrackLabel: String,
    pendingSubtitleOnly: Boolean,
    pendingAutoDownload: Boolean = false,
    onPendingHandled: () -> Unit = {},
) {
    LaunchedEffect(pendingUrl, pendingTrackLabel, pendingAutoDownload) {
        if (pendingUrl.isBlank()) return@LaunchedEffect
        viewModel.onUrlChanged(pendingUrl)
        // StateFlow is not snapshot state: collect it directly instead of
        // snapshotFlow, which would only ever emit the initial null.
        val info = viewModel.state.first { it.inspection != null }.inspection!!
        if (pendingTrackLabel.isNotBlank()) {
            info.subtitleTracks.firstOrNull { it.label == pendingTrackLabel }
                ?.let { viewModel.onTrackSelected(it.selectionId) }
        }
        if (pendingSubtitleOnly) viewModel.fetchSubtitleOnly()
        if (pendingAutoDownload) {
            io.saaaveit.app.util.AppLogger.i(
                "SaaaveitShare",
                "autoDownload canRun=${viewModel.canRunPrimaryAction()} blocked=${viewModel.state.value.blockedReason}",
            )
            if (viewModel.canRunPrimaryAction()) {
                viewModel.runPrimaryAction()
            }
        }
        onPendingHandled()
    }
    DownloadScreen(viewModel, modifier, thumbnailPath, onPickFolder, onOpenFolder, onOpenFile)
}

@Composable
fun DownloadScreen(
    viewModel: DownloadViewModel,
    modifier: Modifier = Modifier,
    thumbnailPath: String = "",
    onPickFolder: () -> Unit = {},
    onOpenFolder: () -> Unit = {},
    onOpenFile: (String) -> Unit = {},
) {
    val state by viewModel.state.collectAsState()
    val action = viewModel.primaryAction()
    val canAct = viewModel.canRunPrimaryAction()
    val effectiveThumbnail = state.cachedThumbnailPath.ifBlank { thumbnailPath }

    Scaffold(
        modifier = modifier.testTagUnique(DownloadTestTags.SCREEN),
        bottomBar = {
            downloadActionBar(
                state = state,
                action = action,
                enabled = canAct,
                onPrimary = viewModel::runPrimaryAction,
                onCancel = viewModel::cancel,
            )
        },
    ) { padding ->
        var formatExpanded by rememberSaveable { mutableStateOf(true) }
        var saveExpanded by rememberSaveable { mutableStateOf(false) }
        val scrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
        // Starting a download collapses the pickers so progress, hero and
        // actions all fit on one screen without scrolling.
        LaunchedEffect(state.isDownloading) {
            if (state.isDownloading) {
                formatExpanded = false
                saveExpanded = false
                scrollState.scrollTo(0)
            }
        }
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(scrollState)
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(CARD_GAP),
        ) {
            Text("Download", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.testTagUnique(DownloadTestTags.HEADER))
            topProgress(state)
            VideoCard(state, effectiveThumbnail, viewModel)
            if (state.inspection != null) {
                formatCard(state, viewModel, onOpenFile, formatExpanded) { formatExpanded = it }
            }
            if (state.subtitlesEnabled) {
                subtitleCard(state, viewModel)
            }
            saveCard(state, onPickFolder, onOpenFolder, onOpenFile, saveExpanded) { saveExpanded = it }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun Modifier.testTagUnique(tag: String): Modifier = this.semantics { set(SemanticsProperties.TestTag, tag) }

@Composable
private fun SectionCard(
    title: String,
    note: String = "",
    tag: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTagUnique(tag),
        shape = RoundedCornerShape(Tokens.Radii.card.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            if (title.isNotBlank()) {
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            if (note.isNotBlank()) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (title.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
            }
            content()
        }
    }
}

@Composable
@Suppress("LongParameterList", "FunctionNaming")
private fun CollapsibleSectionCard(
    title: String,
    tag: String,
    headerTag: String,
    summary: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTagUnique(tag),
        shape = RoundedCornerShape(Tokens.Radii.card.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { onExpandedChange(!expanded) }
                        .semantics {
                            contentDescription = if (expanded) "Collapse $title" else "Expand $title"
                        }.testTagUnique(headerTag),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    if (!expanded && summary.isNotBlank()) {
                        Text(
                            summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector =
                        if (expanded) {
                            Icons.Filled.KeyboardArrowDown
                        } else {
                            Icons.AutoMirrored.Filled.KeyboardArrowRight
                        },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded) {
                Spacer(Modifier.height(12.dp))
                content()
            }
        }
    }
}

@Composable
private fun topProgress(state: DownloadUiState) {
    if (!state.isDownloading && state.pendingCount == 0) return
    val palette = downloadPalette()
    val waiting = !state.isDownloading && state.pendingCount > 0
    val stageText =
        when {
            waiting -> "Waiting to start"
            else -> DownloadFormatting.stageLabel(state.stage, state.indeterminate)
        }
    val percentText =
        when {
            waiting || state.indeterminate -> "…"
            else -> "${state.percent}%"
        }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                stageText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTagUnique(DownloadTestTags.STAGE_LINE),
            )
            Text(
                percentText,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTagUnique(DownloadTestTags.PERCENT),
            )
        }
        Spacer(Modifier.height(4.dp))
        if (waiting || state.indeterminate) {
            LinearProgressIndicator(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(Tokens.Radii.xs.dp))
                        .testTagUnique(DownloadTestTags.PROGRESS),
                color = palette.accent,
            )
        } else {
            LinearProgressIndicator(
                progress = { state.percent.coerceIn(0, 99) / 100f },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .testTagUnique(DownloadTestTags.PROGRESS),
                color = palette.accent,
            )
        }
    }
}

@Composable
private fun VideoCard(state: DownloadUiState, thumbnailPath: String, viewModel: DownloadViewModel) {
    SectionCard(title = "", tag = DownloadTestTags.VIDEO_CARD) {
        val info = state.inspection
        if (info != null) {
            videoHero(info, thumbnailPath)
            Spacer(Modifier.height(12.dp))
        } else if (state.isInspecting) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(RoundedCornerShape(Tokens.Radii.card.dp))
                    .background(downloadPalette().surfaceAlt)
                    .testTagUnique(DownloadTestTags.INSPECT_LOADING)
                    .semantics { contentDescription = "Inspecting" },
            )
            Spacer(Modifier.height(12.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = state.url,
                onValueChange = viewModel::onUrlChanged,
                modifier = Modifier.weight(1f).testTagUnique(DownloadTestTags.URL_FIELD),
                label = { Text("Video URL") },
                singleLine = true,
            )
            urlActionButton(state, viewModel)
        }
        if (state.infoError.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                state.infoError,
                color = downloadPalette().error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTagUnique(DownloadTestTags.INFO_ERROR),
            )
        }
    }
}

@Composable
private fun urlActionButton(
    state: DownloadUiState,
    viewModel: DownloadViewModel,
) {
    val clipboardManager = LocalClipboardManager.current
    IconButton(
        onClick = {
            if (state.url.isEmpty()) {
                clipboardManager
                    .getText()
                    ?.text
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let(viewModel::onUrlChanged)
            } else {
                viewModel.onClearUrl()
            }
        },
        modifier = Modifier.size(48.dp).testTagUnique(DownloadTestTags.URL_ACTION_BUTTON),
    ) {
        if (state.url.isEmpty()) {
            Icon(
                imageVector = SaaaveitIcons.Paste,
                contentDescription = "Paste link",
                tint = MaterialTheme.colorScheme.primary,
            )
        } else {
            Icon(
                imageVector = SaaaveitIcons.X,
                contentDescription = "Clear",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
@Suppress("LongMethod")
private fun videoHero(info: InspectionResult, thumbnailPath: String) {
    val palette = downloadPalette()
    val localPath = thumbnailPath.removePrefix("file://").removePrefix("file:")
    val path = localPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
    Row(
        Modifier.fillMaxWidth().testTagUnique(DownloadTestTags.HERO),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .width(HERO_THUMB_WIDTH)
                .aspectRatio(HERO_ASPECT_RATIO)
                .clip(RoundedCornerShape(Tokens.Radii.card.dp))
                .background(palette.surfaceAlt)
                .testTagUnique(DownloadTestTags.HERO_THUMB),
        ) {
            if (path != null) {
                AsyncImage(
                    model = path,
                    contentDescription = "Video thumbnail",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            val duration = DownloadFormatting.formatDuration(info.duration)
            if (duration.isNotBlank()) {
                Text(
                    duration,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .background(palette.scrim, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                            .testTagUnique(DownloadTestTags.HERO_DURATION),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                info.title.ifBlank { "Untitled video" },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTagUnique(DownloadTestTags.HERO_TITLE),
            )
            val channel = info.uploader.ifBlank { "Unknown channel" }
            Text(
                channel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTagUnique(DownloadTestTags.HERO_CHANNEL),
            )
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()).testTagUnique(DownloadTestTags.HERO_CHIPS),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (info.language.isBlank()) {
                    Chip("Original language unknown")
                } else {
                    Chip(
                        "${DownloadFormatting.languageLabel(info.language)} · original",
                        warning = !DownloadFormatting.isEnglishLanguage(info.language),
                    )
                }
                info.codecs.forEach { codec -> Chip(DownloadFormatting.codecLabel(codec)) }
            }
        }
    }
}

@Composable
@Suppress("FunctionNaming")
private fun Chip(
    text: String,
    warning: Boolean = false,
) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (warning) FontWeight.SemiBold else FontWeight.Normal,
        color = if (warning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            Modifier
                .background(
                    if (warning) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(Tokens.Radii.md.dp),
                ).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
private fun formatCard(
    state: DownloadUiState,
    viewModel: DownloadViewModel,
    onOpenFile: (String) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    CollapsibleSectionCard(
        title = "Format",
        tag = DownloadTestTags.FORMAT_CARD,
        headerTag = DownloadTestTags.FORMAT_HEADER,
        summary = formatSummary(state),
        expanded = expanded,
        onExpandedChange = onExpandedChange,
    ) {
        formatSelection(state, viewModel, onOpenFile)
        if (state.selectionError.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                state.selectionError,
                color = downloadPalette().warning,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTagUnique(DownloadTestTags.SELECTION_ERROR),
            )
        }
    }
}

private fun formatSummary(state: DownloadUiState): String {
    val base = selectedFormatText(state.selectedFormat).removePrefix("Selected: ")
    return if (state.alreadyDownloaded) "$base · Already downloaded" else base
}

@Composable
private fun formatSelection(
    state: DownloadUiState,
    viewModel: DownloadViewModel,
    onOpenFile: (String) -> Unit,
) {
    val info = state.inspection ?: return
    codecChips(state, info, viewModel)
    Spacer(Modifier.height(12.dp))
    qualityChips(state, info, viewModel)
    Spacer(Modifier.height(10.dp))
    Text(
        selectedFormatText(state.selectedFormat),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTagUnique(DownloadTestTags.SELECTION_LINE),
    )
    if (state.alreadyDownloaded) {
        Spacer(Modifier.height(10.dp))
        alreadyDownloadedBanner(state, onOpenFile)
    }
}

@Composable
private fun codecChips(
    state: DownloadUiState,
    info: InspectionResult,
    viewModel: DownloadViewModel,
) {
    Text(
        "Codec",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(6.dp))
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        selectableChip(
            label = "Best",
            selected = state.selectedCodec.equals(DownloadViewModel.CODEC_BEST, ignoreCase = true),
            enabled = !state.isDownloading,
            tag = DownloadTestTags.CODEC_CHIP_PREFIX + DownloadViewModel.CODEC_BEST,
            modifier = Modifier.weight(1f),
        ) { viewModel.onCodecSelected(DownloadViewModel.CODEC_BEST) }
        info.codecs.forEach { codec ->
            selectableChip(
                label = DownloadFormatting.codecLabel(codec),
                selected = state.selectedCodec.equals(codec, ignoreCase = true),
                enabled = !state.isDownloading,
                tag = DownloadTestTags.CODEC_CHIP_PREFIX + codec.lowercase(),
                modifier = Modifier.weight(1f),
            ) { viewModel.onCodecSelected(codec) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun qualityChips(
    state: DownloadUiState,
    info: InspectionResult,
    viewModel: DownloadViewModel,
) {
    Text(
        "Quality",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(6.dp))
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        qualityHeights(info, state.selectedCodec).forEach { height ->
            selectableChip(
                label = DownloadFormatting.resolutionLabel(height),
                selected = state.selectedResolution == height,
                enabled = !state.isDownloading,
                tag = DownloadTestTags.QUALITY_CHIP_PREFIX + height,
            ) { viewModel.onResolutionSelected(height) }
        }
    }
}

private fun qualityHeights(
    info: InspectionResult,
    codec: String,
): List<Int> {
    val pool =
        if (codec.equals(DownloadViewModel.CODEC_BEST, ignoreCase = true)) {
            info.formats
        } else {
            info.formats.filter { it.codec.equals(codec, ignoreCase = true) }
        }
    return listOf(DownloadViewModel.RESOLUTION_BEST) +
        pool.map { it.height }.filter { it > 0 }.distinct().sortedDescending()
}

private fun selectedFormatText(chosen: FormatOption?): String =
    when {
        chosen == null -> "No format available for this selection."
        chosen.codec == DownloadViewModel.CODEC_BEST -> "Selected: Best available"
        else -> {
            val codec = DownloadFormatting.codecLabel(chosen.codec)
            val res = DownloadFormatting.resolutionLabel(chosen.height)
            val ext = chosen.ext.takeIf { it.isNotBlank() }?.let { " · ${it.uppercase()}" }.orEmpty()
            val merge = if (chosen.mergeRequired) " · video+audio merge" else ""
            "Selected: $codec $res · ${DownloadFormatting.formatBytes(chosen.sizeBytes)}$ext$merge"
        }
    }

@Composable
private fun alreadyDownloadedBanner(
    state: DownloadUiState,
    onOpenFile: (String) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Tokens.Radii.sm.dp))
            .background(downloadPalette().accentSoft)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTagUnique(DownloadTestTags.ALREADY_DOWNLOADED),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Already downloaded",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = downloadPalette().accentOnTint,
            modifier = Modifier.weight(1f),
        )
        if (state.savedVideoUri.isNotBlank()) {
            OutlinedButton(
                shape = RoundedCornerShape(Tokens.Radii.md.dp),
                onClick = { onOpenFile(state.savedVideoUri) },
                modifier = Modifier.testTagUnique(DownloadTestTags.OPEN_DOWNLOADED),
            ) { Text("Open") }
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun selectableChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = downloadPalette()
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(Tokens.Radii.md.dp))
            .background(if (selected) palette.accentSoft else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) {
                this.selected = selected
                contentDescription = label
            }.testTagUnique(tag)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) palette.accentOnTint else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionDropdown(
    label: String,
    options: List<Pair<String, String>>,
    selectedValue: String,
    onSelected: (String) -> Unit,
    enabled: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (enabled) expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = options.firstOrNull { it.first == selectedValue }?.second.orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            enabled = enabled,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth().testTagUnique(tag),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (value, text) ->
                DropdownMenuItem(text = { Text(text) }, onClick = { onSelected(value); expanded = false })
            }
        }
    }
}

@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod", "LongParameterList")
private fun subtitleCard(state: DownloadUiState, viewModel: DownloadViewModel) {
    val tracks = state.inspection?.subtitleTracks.orEmpty()
    val english =
        tracks.firstOrNull { it.code.equals("en", ignoreCase = true) && it.kind == SubtitleKind.MANUAL }
    val radioTracks =
        listOfNotNull(
            english,
            tracks.firstOrNull { it.code.equals("en", ignoreCase = true) && it.kind == SubtitleKind.AUTO },
            tracks.firstOrNull { it.isOriginal && it.kind == SubtitleKind.MANUAL },
            tracks.firstOrNull { it.isOriginal && it.kind == SubtitleKind.AUTO },
            tracks.firstOrNull(),
        ).distinctBy { it.selectionId }.take(2)
    val others = tracks.filter { track -> radioTracks.none { it.selectionId == track.selectionId } }
    SectionCard(title = "Subtitle", tag = DownloadTestTags.SUBTITLE_CARD) {
        if (state.inspection != null && tracks.isEmpty()) {
            Text(
                "No subtitle tracks available.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTagUnique(DownloadTestTags.TRACK_NO_TRACKS),
            )
        }
        val enabled = state.inspection != null && !state.isDownloading && !state.isInspecting
        RadioRow("None — video only", state.selectedTrack == null, enabled, DownloadTestTags.TRACK_NONE) { viewModel.onTrackSelected("") }
        radioTracks.forEach { track ->
            val tag =
                if (track.selectionId == english?.selectionId) {
                    DownloadTestTags.TRACK_ENGLISH
                } else {
                    "download_track_${track.code}_${track.kind.wireValue}"
                }
            RadioRow(
                track.label + if (track.isOriginal) " · original" else "",
                state.selectedTrackId == track.selectionId,
                enabled,
                tag,
            ) {
                viewModel.onTrackSelected(track.selectionId)
            }
        }
        if (others.isNotEmpty()) {
            SelectionDropdown(
                label = "More subtitles",
                options = others.map { it.selectionId to "${it.name} · ${it.kind.wireValue}" },
                selectedValue = if (others.any { it.selectionId == state.selectedTrackId }) state.selectedTrackId else "",
                onSelected = viewModel::onTrackSelected,
                enabled = enabled,
                tag = DownloadTestTags.TRACK_MORE,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (state.inspection != null && tracks.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Selected: ${state.selectedTrack?.label ?: "None — video only"}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f).testTagUnique(DownloadTestTags.TRACK_SUMMARY),
                )
                if (state.selectedTrack != null) {
                    OutlinedButton(
                        shape = RoundedCornerShape(Tokens.Radii.md.dp),
                        onClick = viewModel::fetchSubtitleOnly,
                        enabled = !state.isDownloading && !state.isInspecting,
                        modifier = Modifier.testTagUnique(DownloadTestTags.FETCH_SUBTITLE_ONLY),
                    ) {
                        Text("Subtitle only")
                    }
                }
            }
        }
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, enabled: Boolean, tag: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .testTagUnique(tag)
            .semantics(mergeDescendants = true) {
            this.selected = selected
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun saveSummary(state: DownloadUiState): String {
    val folder = DownloadFormatting.folderDisplayName(state.saveTreeUri)
    val suffix =
        when {
            state.isDownloading -> "Downloading"
            state.pendingCount > 0 -> "Waiting"
            state.videoOutcome == LegOutcome.OK.wireValue -> "Saved"
            state.videoOutcome == LegOutcome.FAILED.wireValue -> "Failed"
            else -> ""
        }
    return if (suffix.isEmpty()) folder else "$folder · $suffix"
}

@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod", "LongParameterList")
private fun saveCard(
    state: DownloadUiState,
    onPickFolder: () -> Unit,
    onOpenFolder: () -> Unit,
    onOpenFile: (String) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    val palette = downloadPalette()
    CollapsibleSectionCard(
        title = "Save",
        tag = DownloadTestTags.SAVE_CARD,
        headerTag = DownloadTestTags.SAVE_HEADER,
        summary = saveSummary(state),
        expanded = expanded,
        onExpandedChange = onExpandedChange,
    ) {
        Row(Modifier.fillMaxWidth().testTagUnique(DownloadTestTags.FOLDER_ROW), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    DownloadFormatting.folderDisplayName(state.saveTreeUri),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(
                shape = RoundedCornerShape(Tokens.Radii.md.dp),
                onClick = onPickFolder,
                enabled = !state.isDownloading,
                modifier = Modifier.testTagUnique(DownloadTestTags.FOLDER_CHANGE),
            ) { Text("Folder") }
            Spacer(Modifier.width(6.dp))
            OutlinedButton(
                shape = RoundedCornerShape(Tokens.Radii.md.dp),
                onClick = onOpenFolder,
                enabled = state.saveTreeUri.isNotBlank(),
                modifier = Modifier.testTagUnique(DownloadTestTags.FOLDER_OPEN),
            ) {
                Text("Open")
            }
        }
        if (state.videoOutcome.isNotEmpty() || state.subtitleOutcome.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            OutcomeRow("Video", state.videoOutcome, DownloadTestTags.OUTCOME_VIDEO)
            if (state.subtitleOutcome != "skipped") OutcomeRow("Subtitle", state.subtitleOutcome, DownloadTestTags.OUTCOME_SUBTITLE)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.savedVideoUri.isNotBlank())
                    OutlinedButton(shape = RoundedCornerShape(Tokens.Radii.md.dp), onClick = {
                    onOpenFile(state.savedVideoUri)
                }, modifier = Modifier.testTagUnique(DownloadTestTags.OPEN_VIDEO)) { Text("Open video") }
                if (state.savedSubtitleUri.isNotBlank())
                    OutlinedButton(shape = RoundedCornerShape(Tokens.Radii.md.dp), onClick = {
                    onOpenFile(state.savedSubtitleUri)
                }, modifier = Modifier.testTagUnique(DownloadTestTags.OPEN_SUBTITLE)) { Text("Open subtitle") }
            }
        }
        if (state.notice.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(state.notice, color = palette.warning, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTagUnique(DownloadTestTags.NOTICE))
        }
    }
}

@Composable
private fun OutcomeRow(label: String, outcome: String, tag: String) {
    val mark = DownloadFormatting.outcomeMark(outcome)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).testTagUnique(tag).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$label:", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(64.dp))
        StatusMark(mark)
        Spacer(Modifier.width(8.dp))
        Text(DownloadFormatting.outcomeWord(outcome), style = MaterialTheme.typography.bodySmall)
    }
}

private fun downloadingStatusText(state: DownloadUiState): String {
    val stage = DownloadFormatting.stageLabel(state.stage, state.indeterminate)
    return if (state.indeterminate || state.stage.isBlank()) {
        stage.ifBlank { "Downloading…" }
    } else {
        "$stage · ${state.percent}%"
    }
}

@Composable
private fun downloadActionBar(state: DownloadUiState, action: DownloadPrimaryAction, enabled: Boolean, onPrimary: () -> Unit, onCancel: () -> Unit) {
    val palette = downloadPalette()
    Surface(shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface, modifier = Modifier.testTagUnique(DownloadTestTags.ACTION_BAR)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            val failure = state.failure
            if (failure != null && failure.active) {
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier.fillMaxWidth().clip(
                        RoundedCornerShape(Tokens.Radii.sm.dp),
                    ).background(palette.error.copy(alpha = 0.12f))
                    .padding(10.dp)
                    .testTagUnique(DownloadTestTags.FAILURE_BANNER),
                ) {
                    Text(failure.title, fontWeight = FontWeight.SemiBold, color = palette.error)
                    Text(failure.detail, style = MaterialTheme.typography.bodySmall)
                    Text(failure.remediation, style = MaterialTheme.typography.bodySmall, color = palette.muted)
                    TextButton(
                        shape = RoundedCornerShape(Tokens.Radii.md.dp),
                        onClick = onPrimary,
                        enabled = state.inspection != null && !state.isInspecting && !state.isDownloading,
                    ) { Text("Retry") }
                }
            }
            if (state.blockedReason.isNotBlank() && state.blockedReason != state.infoError) {
                Spacer(Modifier.height(8.dp))
                Text(
                    state.blockedReason,
                    color =
                        if (state.failure?.active == true) {
                            palette.warning
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTagUnique(DownloadTestTags.BLOCKED_REASON),
                )
            }
            Spacer(Modifier.height(8.dp))
            actionButtonRow(state, action, enabled, onPrimary, onCancel)
            }
    }
}

@Composable
private fun actionButtonRow(
    state: DownloadUiState,
    action: DownloadPrimaryAction,
    enabled: Boolean,
    onPrimary: () -> Unit,
    onCancel: () -> Unit,
) {
    val palette = downloadPalette()
    if (action == DownloadPrimaryAction.DOWNLOADING) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                downloadingStatusText(state),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                shape = RoundedCornerShape(Tokens.Radii.md.dp),
                onClick = onCancel,
                modifier = Modifier.heightIn(min = 48.dp).testTagUnique(DownloadTestTags.CANCEL_ACTION),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.error),
            ) { Text("Cancel") }
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                shape = RoundedCornerShape(Tokens.Radii.md.dp),
                onClick = onPrimary,
                enabled = enabled,
                modifier = Modifier.weight(
                    1f,
                ).heightIn(min = 48.dp)
                .testTagUnique(DownloadTestTags.PRIMARY_ACTION)
                .semantics { contentDescription = action.label },
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor =
                        Color(if (isSystemInDarkTheme()) Tokens.Dark.accentInk else Tokens.Light.accentInk),
                ),
            ) { Text(action.label) }
            if (state.canCancel) {
                OutlinedButton(
                    shape = RoundedCornerShape(Tokens.Radii.md.dp),
                    onClick = onCancel,
                    modifier = Modifier.heightIn(min = 48.dp).testTagUnique(DownloadTestTags.CANCEL_ACTION),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.error),
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun StatusMark(state: Tokens.StatusMarkState) {
    val palette = downloadPalette()
    val color = when (state.tone) {
        Tokens.SemanticTone.OK -> palette.success
        Tokens.SemanticTone.WARN -> palette.warning
        Tokens.SemanticTone.ERR -> palette.error
        Tokens.SemanticTone.INFO -> palette.info
        Tokens.SemanticTone.ACC -> palette.accent
        Tokens.SemanticTone.MUTED -> palette.muted
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (state.showRing) {
            Box(Modifier.size(16.dp).border(1.dp, color, CircleShape), contentAlignment = Alignment.Center) {
                Text(state.glyph, color = color, style = MaterialTheme.typography.labelSmall)
            }
        } else {
            Text(state.glyph, color = color, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(4.dp))
        Text(state.word, color = color, style = MaterialTheme.typography.labelSmall)
    }
}

private data class DownloadPalette(
    val success: Color,
    val warning: Color,
    val error: Color,
    val info: Color,
    val muted: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentOnTint: Color,
    val surfaceAlt: Color,
    val scrim: Color,
)

@Composable
private fun downloadPalette(): DownloadPalette {
    val dark = isSystemInDarkTheme()
    val accent = Tokens.Accents.resolve(AccentName.COBALT, dark)
    return DownloadPalette(
        success = Color(if (dark) Tokens.Dark.success else Tokens.Light.success),
        warning = Color(if (dark) Tokens.Dark.warning else Tokens.Light.warning),
        error = Color(if (dark) Tokens.Dark.error else Tokens.Light.error),
        info = Color(if (dark) Tokens.Dark.info else Tokens.Light.info),
        muted = Color(if (dark) Tokens.Dark.textMuted else Tokens.Light.textMuted),
        accent = Color(accent.accent),
        accentSoft = Color(accent.accentSoft),
        accentOnTint = Color(accent.accentOnTint),
        surfaceAlt = Color(if (dark) Tokens.Dark.surfaceAlt else Tokens.Light.surfaceAlt),
        scrim = Color(if (dark) Tokens.Dark.scrim else Tokens.Light.scrim),
    )
}
