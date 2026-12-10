package io.saaaveit.app.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import io.saaaveit.app.navigation.FailureBannerUi
import io.saaaveit.app.navigation.HistoryRowUi
import io.saaaveit.app.navigation.LibraryActiveJobUi
import io.saaaveit.app.navigation.LibraryUiState
import io.saaaveit.app.ui.theme.Tokens
import java.io.File

@Composable
@Suppress("LongParameterList", "FunctionNaming")
fun LibraryScreen(
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
    failure: FailureBannerUi? = null,
    reducedMotion: Boolean = false,
    onRetryFailure: () -> Unit = {},
    onViewLog: () -> Unit = {},
    onGoToDownload: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val effectiveFailure = failure ?: state.failure
    LibraryContent(
        state = state,
        failure = effectiveFailure,
        reducedMotion = reducedMotion,
        onSelect = viewModel::select,
        onDismissDetail = viewModel::dismissDetail,
        onOpen = viewModel::open,
        onReveal = viewModel::reveal,
        onCopyUri = viewModel::copyUri,
        onRedownload = viewModel::redownload,
        onOpenDownloadFolder = viewModel::openDownloadFolder,
        onClearRequested = viewModel::requestClearHistory,
        onClearConfirmed = viewModel::confirmClearHistory,
        onClearDismissed = viewModel::dismissClearHistory,
        onDismissFailure = viewModel::dismissFailure,
        onRetryFailure = onRetryFailure,
        onViewLog = onViewLog,
        onRetryActiveJob = viewModel::retryActiveJob,
        onCancelActiveJob = viewModel::cancelActiveJob,
        onGoToDownload = onGoToDownload,
        modifier = modifier,
    )
}

@Composable
@Suppress("LongParameterList", "LongMethod", "FunctionNaming")
fun LibraryContent(
    state: LibraryUiState,
    failure: FailureBannerUi?,
    reducedMotion: Boolean,
    onSelect: (String) -> Unit,
    onDismissDetail: () -> Unit,
    onOpen: (HistoryRowUi) -> Unit,
    onReveal: (HistoryRowUi) -> Unit,
    onCopyUri: (HistoryRowUi) -> Unit,
    onRedownload: (HistoryRowUi) -> Unit,
    onOpenDownloadFolder: () -> Unit,
    onClearRequested: () -> Unit,
    onClearConfirmed: () -> Unit,
    onClearDismissed: () -> Unit,
    onDismissFailure: () -> Unit,
    onRetryFailure: () -> Unit,
    onViewLog: () -> Unit,
    modifier: Modifier = Modifier,
    onRetryActiveJob: (LibraryActiveJobUi) -> Unit = {},
    onCancelActiveJob: (Long) -> Unit = {},
    onGoToDownload: () -> Unit = {},
) {
    val selected = state.rows.firstOrNull { it.uri == state.selectedUri }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .testTag("libraryPage")
                .padding(horizontal = Tokens.Spacing.lg.dp, vertical = Tokens.Spacing.md.dp),
        verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Library", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "${state.fileCount} ${if (state.fileCount == 1) "file" else "files"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(
                shape = RoundedCornerShape(Tokens.Radii.md.dp),
                onClick = onOpenDownloadFolder,
                modifier = Modifier.heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp).testTag("library.openFolderButton"),
            ) { Text("Folder") }
            Spacer(Modifier.width(Tokens.Spacing.xs.dp))
            OutlinedButton(
                shape = RoundedCornerShape(Tokens.Radii.md.dp),
                onClick = onClearRequested,
                enabled = state.canClear,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp).testTag("library.clearButton"),
            ) { Text("Clear") }
        }

        if (failure != null) {
            FailureBanner(banner = failure, reducedMotion = reducedMotion, onRetry = onRetryFailure, onViewLog = onViewLog, onDismiss = onDismissFailure)
        }
        if (state.statusMessage.isNotEmpty()) {
            Text(
                text = state.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Status: ${state.statusMessage}" },
            )
        }
        if (state.isLoading) LinearProgressIndicator(Modifier.fillMaxWidth())

        if (state.activeJobs.isNotEmpty()) {
            activeJobsSection(
                jobs = state.activeJobs,
                onRetry = onRetryActiveJob,
                onCancel = onCancelActiveJob,
            )
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(Tokens.Radii.card.dp),
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
        ) {
            if (state.rows.isEmpty() && state.activeJobs.isEmpty()) {
                libraryEmptyState(onGoToDownload)
            } else if (state.rows.isEmpty()) {
                Box(Modifier.fillMaxSize().testTag("library.emptyState"), contentAlignment = Alignment.Center) {
                    Text(
            "Nothing downloaded yet",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
                }
            } else {
                LazyColumn(modifier = Modifier.testTag("library.table")) {
                    items(items = state.rows, key = { it.uri }) { row ->
                        historyRow(
                            row = row,
                            onSelect = onSelect,
                            onOpen = onOpen,
                            onReveal = onReveal,
                            onCopyUri = onCopyUri,
                            onRedownload = onRedownload,
                        )
                    }
                }
            }
        }
    }

    if (selected != null) {
        libraryDetailSheet(
            row = selected,
            reducedMotion = reducedMotion,
            onDismiss = onDismissDetail,
            onOpen = onOpen,
            onReveal = onReveal,
            onCopyUri = onCopyUri,
            onRedownload = onRedownload,
        )
    }
    if (state.isClearDialogOpen) {
        ClearHistoryDialog(onConfirm = onClearConfirmed, onDismiss = onClearDismissed)
    }
}

@Composable
private fun activeJobsSection(
    jobs: List<LibraryActiveJobUi>,
    onRetry: (LibraryActiveJobUi) -> Unit,
    onCancel: (Long) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(Tokens.Radii.card.dp),
        modifier = Modifier.fillMaxWidth().testTag("library.activeJobs"),
    ) {
        Column(Modifier.padding(Tokens.Spacing.md.dp), verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm.dp)) {
            Text(
                if (jobs.any { it.failed }) "Needs attention" else "Queue",
                style = MaterialTheme.typography.titleMedium,
            )
            jobs.forEach { job ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            job.title,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            job.stateLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color =
                                if (job.failed) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                        )
                    }
                    if (job.failed) {
                        OutlinedButton(
                            shape = RoundedCornerShape(Tokens.Radii.md.dp),
                            onClick = { onRetry(job) },
                            modifier =
                                Modifier
                                    .heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp)
                                    .testTag("library.activeRetry.${job.id}"),
                        ) { Text("Retry") }
                    } else {
                        OutlinedButton(
                            shape = RoundedCornerShape(Tokens.Radii.md.dp),
                            onClick = { onCancel(job.id) },
                            modifier =
                                Modifier
                                    .heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp)
                                    .testTag("library.activeCancel.${job.id}"),
                        ) { Text("Cancel") }
                    }
                }
            }
        }
    }
}

@Composable
private fun libraryEmptyState(onGoToDownload: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().testTag("library.emptyState").padding(Tokens.Spacing.lg.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Nothing downloaded yet",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Tokens.Spacing.md.dp))
        Button(
            shape = RoundedCornerShape(Tokens.Radii.md.dp),
            onClick = onGoToDownload,
            modifier =
                Modifier
                    .heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp)
                    .testTag("library.emptyGoToDownload"),
        ) { Text("Paste a link") }
    }
}

@Composable
@Suppress("LongMethod")
private fun historyRow(
    row: HistoryRowUi,
    onSelect: (String) -> Unit,
    onOpen: (HistoryRowUi) -> Unit,
    onReveal: (HistoryRowUi) -> Unit,
    onCopyUri: (HistoryRowUi) -> Unit,
    onRedownload: (HistoryRowUi) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(if (row.selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
                .clickable(
                    role = Role.Button,
                    onClickLabel = "Open ${row.name}",
                ) { onOpen(row) }
                .padding(horizontal = Tokens.Spacing.md.dp, vertical = Tokens.Spacing.sm.dp)
                .semantics {
                    contentDescription =
                        "${row.kindLabel}: ${row.name}, ${row.detail}, ${row.sizeText}, ${row.whenText}"
                }.testTag("library.row.${row.uri}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CachedThumbnail(row)
        Spacer(Modifier.width(Tokens.Spacing.md.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = row.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color =
                    if (row.exists) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
            )
            Text(
                text =
                    listOf(row.kindLabel, row.detail, row.sizeText, row.whenText)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("library.when.${row.index}"),
            )
        }
        if (!row.exists) {
            Text(
                text = "Missing",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = Tokens.Spacing.xs.dp).testTag("library.missing.${row.uri}"),
            )
        }
        Box {
            IconButton(
                onClick = { menuOpen = true },
                modifier =
                    Modifier
                        .size(Tokens.Accessibility.minTouchTargetDp.dp)
                        .semantics { contentDescription = "More actions for ${row.name}" },
            ) {
                Icon(Icons.Default.MoreVert, contentDescription = null)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Details") },
                    onClick = {
                        menuOpen = false
                        onSelect(row.uri)
                    },
                )
                DropdownMenuItem(
                    text = { Text("Show in folder") },
                    onClick = {
                        menuOpen = false
                        onReveal(row)
                    },
                )
                DropdownMenuItem(
                    text = { Text("Copy URI") },
                    onClick = {
                        menuOpen = false
                        onCopyUri(row)
                    },
                )
                DropdownMenuItem(
                    text = { Text("Re-download") },
                    onClick = {
                        menuOpen = false
                        onRedownload(row)
                    },
                )
            }
        }
    }
}

@Composable
private fun CachedThumbnail(row: HistoryRowUi) {
    val shape = RoundedCornerShape(Tokens.Radii.xs.dp)
    val modifier = Modifier.size(width = 64.dp, height = 36.dp).clip(shape)
    if (row.thumbnailPath.isBlank()) {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant))
    } else {
        AsyncImage(
            model = File(row.thumbnailPath),
            contentDescription = "Cached thumbnail for ${row.name}",
            contentScale = ContentScale.Crop,
            modifier = modifier,
            placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
            error = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod")
private fun libraryDetailSheet(
    row: HistoryRowUi,
    reducedMotion: Boolean,
    onDismiss: () -> Unit,
    onOpen: (HistoryRowUi) -> Unit,
    onReveal: (HistoryRowUi) -> Unit,
    onCopyUri: (HistoryRowUi) -> Unit,
    onRedownload: (HistoryRowUi) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, modifier = Modifier.testTag("library.drawer")) {
        AnimatedVisibility(
            visible = true,
            enter = if (reducedMotion) EnterTransition.None else fadeIn(),
            exit = if (reducedMotion) ExitTransition.None else fadeOut(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Tokens.Spacing.lg.dp, vertical = Tokens.Spacing.sm.dp),
                verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm.dp),
            ) {
                Text(
                    row.name,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.testTag("library.drawerName"),
                )
                if (!row.exists) Text("Missing from disk", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                DetailFact("Kind", row.kindLabel, "library.drawerKind")
                DetailFact("Used", row.detail.ifBlank { "—" }, "library.drawerUsed")
                DetailFact("Size", row.sizeText, "library.drawerSize")
                DetailFact("Saved", row.whenText, "library.drawerWhen")
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        shape = RoundedCornerShape(Tokens.Radii.md.dp),
                        onClick = {
                        onOpen(row)
                    },
                        enabled = row.exists,
                        modifier = Modifier.weight(
                        1f,
                    ).heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp).testTag("library.drawerOpen"),
                    ) { Text("Open") }
                    OutlinedButton(
                        shape = RoundedCornerShape(Tokens.Radii.md.dp),
                        onClick = {
                        onReveal(row)
                    },
                        modifier = Modifier.weight(
                        1f,
                    ).heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp).testTag("library.drawerFolder"),
                    ) { Text("Folder") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        shape = RoundedCornerShape(Tokens.Radii.md.dp),
                        onClick = {
                        onCopyUri(row)
                    },
                        modifier = Modifier.weight(
                        1f,
                    ).heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp).testTag("library.drawerCopy"),
                    ) { Text("Copy URI") }
                    OutlinedButton(
                        shape = RoundedCornerShape(Tokens.Radii.md.dp),
                        onClick = {
                        onRedownload(row)
                    },
                        modifier = Modifier.weight(
                        1f,
                    ).heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp).testTag("library.drawerRedownload"),
                    ) { Text("Re-download") }
                }
                Spacer(Modifier.height(Tokens.Spacing.md.dp))
            }
        }
    }
}

@Composable
private fun DetailFact(label: String, value: String, tag: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(72.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag(tag))
    }
}

@Composable
fun ClearHistoryDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { cancelFocus.requestFocus() } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false)) {
        Surface(
            shape = RoundedCornerShape(Tokens.Radii.dialog.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().testTag("library.clearDialog"),
        ) {
            Column(Modifier.padding(Tokens.Spacing.lg.dp), verticalArrangement = Arrangement.spacedBy(Tokens.Spacing.sm.dp)) {
                Text("Clear download history?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("library.clearTitle"))
                Text(
                    "Downloaded files stay on disk.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("library.clearBody"),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(
                        shape = RoundedCornerShape(Tokens.Radii.md.dp),
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(
                            min = Tokens.Accessibility.minTouchTargetDp.dp,
                        ).focusRequester(cancelFocus).focusable().testTag("library.clearCancel"),
                    ) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(Tokens.Spacing.md.dp))
                    Button(
                        shape = RoundedCornerShape(Tokens.Radii.md.dp),
                        onClick = onConfirm,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        modifier =
                            Modifier
                                .heightIn(min = Tokens.Accessibility.minTouchTargetDp.dp)
                                .testTag("library.clearConfirm"),
                    ) {
                        Text("Clear")
                    }
                }
            }
        }
    }
}
