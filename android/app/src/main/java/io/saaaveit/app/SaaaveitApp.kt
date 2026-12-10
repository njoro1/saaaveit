package io.saaaveit.app

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.data.repository.PreferencesRepository
import io.saaaveit.app.engine.MediaEngine
import io.saaaveit.app.navigation.Routes
import io.saaaveit.app.ui.components.SaaaveitIcons
import io.saaaveit.app.ui.download.DownloadJobController
import io.saaaveit.app.ui.download.DownloadRoute
import io.saaaveit.app.ui.library.LibraryScreen
import io.saaaveit.app.ui.library.LibraryViewModel
import io.saaaveit.app.ui.settings.SettingsScreen
import io.saaaveit.app.ui.theme.SaaaveitTheme
import io.saaaveit.app.ui.theme.Tokens
import kotlinx.coroutines.launch

/** A re-download request handed from Library to Download (desktop parity). */
private data class PendingRedownload(
    val url: String,
    val trackLabel: String,
    val subtitleOnly: Boolean,
)

/**
 * The final application shell: tokens, three destinations kept alive, and the
 * status narration each screen owns. No quick-actions destination in v1.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Suppress("LongParameterList", "LongMethod", "FunctionNaming")
@Composable
fun SaaaveitApp(
    engine: MediaEngine,
    preferences: PreferencesRepository,
    jobs: DownloadRepository,
    controller: DownloadJobController,
    shareRequest: ShareRequest? = null,
    onShareConsumed: () -> Unit = {},
) {
    val shell: ShellViewModel = hiltViewModel()
    val theme by shell.theme.collectAsStateWithLifecycle()
    val accent by shell.accent.collectAsStateWithLifecycle()
    val comfortable by shell.comfortable.collectAsStateWithLifecycle()
    val reducedMotion by shell.reducedMotion.collectAsStateWithLifecycle()

    SaaaveitTheme(
        theme = theme,
        accent = accent,
        comfortable = comfortable,
        reducedMotion = reducedMotion,
    ) {
        val navController: NavHostController = rememberNavController()
        var pendingRedownload by remember { mutableStateOf<PendingRedownload?>(null) }
        var pendingShare by remember { mutableStateOf<ShareRequest?>(null) }
        var selected by remember { mutableStateOf(Routes.DOWNLOAD) }

        // First run (no folder chosen yet): ask once per session. "Not now"
        // suppresses it until the next cold start; Settings can fix it later.
        var treeUri by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) { preferences.downloadTreeUri.collect { treeUri = it } }
        // Process death (update, force-stop, reboot) can orphan a RUNNING row
        // with no live worker. Kicking the lane on cold start lets the
        // worker's stale-running recovery requeue and resume it; the KEEP
        // policy makes this a no-op while a download is legitimately running.
        LaunchedEffect(Unit) { controller.startQueue() }
        var folderPromptDismissed by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val folderPicker =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                val picked = uri ?: return@rememberLauncherForActivityResult
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        picked,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
                scope.launch { preferences.setDownloadTreeUri(picked.toString()) }
            }
        LaunchedEffect(shareRequest) {
            val request = shareRequest ?: return@LaunchedEffect
            pendingShare = request
            selected = Routes.DOWNLOAD
            navController.navigate(Routes.DOWNLOAD) { launchSingleTop = true }
            onShareConsumed()
        }

        Scaffold(
            modifier = Modifier.semantics { testTagsAsResourceId = true },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = selected == Routes.DOWNLOAD,
                        onClick = {
                            selected = Routes.DOWNLOAD
                            navController.navigate(Routes.DOWNLOAD)
                        },
                        icon = { Icon(SaaaveitIcons.Download, contentDescription = null) },
                        label = { Text("Download") },
                    )
                    NavigationBarItem(
                        selected = selected == Routes.LIBRARY,
                        onClick = {
                            selected = Routes.LIBRARY
                            navController.navigate(Routes.LIBRARY)
                        },
                        icon = { Icon(SaaaveitIcons.Folder, contentDescription = null) },
                        label = { Text("Library") },
                    )
                    NavigationBarItem(
                        selected = selected == Routes.SETTINGS,
                        onClick = {
                            selected = Routes.SETTINGS
                            navController.navigate(Routes.SETTINGS)
                        },
                        icon = { Icon(SaaaveitIcons.Tune, contentDescription = null) },
                        label = { Text("Settings") },
                    )
                }
            },
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = Routes.DOWNLOAD,
                modifier = Modifier.padding(padding),
            ) {
                composable(Routes.DOWNLOAD) {
                    DownloadRoute(
                        engine = engine,
                        preferences = preferences,
                        jobs = jobs,
                        controller = controller,
                        pendingUrl = pendingShare?.url ?: pendingRedownload?.url.orEmpty(),
                        pendingTrackLabel = if (pendingShare != null) "" else pendingRedownload?.trackLabel.orEmpty(),
                        pendingSubtitleOnly = pendingShare == null && pendingRedownload?.subtitleOnly == true,
                        pendingAutoDownload = pendingShare?.quickDownload == true,
                        onPendingHandled = { pendingShare = null },
                    )
                }
                composable(Routes.LIBRARY) {
                    val library: LibraryViewModel = hiltViewModel()
                    LaunchedEffect(Unit) {
                        library.redownloadRequests.collect { request ->
                            pendingRedownload =
                                PendingRedownload(
                                    url = request.url,
                                    trackLabel = request.detail,
                                    subtitleOnly = request.isSubtitle,
                                )
                            selected = Routes.DOWNLOAD
                            navController.navigate(Routes.DOWNLOAD)
                        }
                    }
                    LibraryScreen(
                        viewModel = library,
                        reducedMotion = reducedMotion,
                        onGoToDownload = {
                            selected = Routes.DOWNLOAD
                            navController.navigate(Routes.DOWNLOAD)
                        },
                    )
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen()
                }
            }
        }

        if (treeUri?.isBlank() == true && !folderPromptDismissed) {
            AlertDialog(
                onDismissRequest = { folderPromptDismissed = true },
                title = { Text("Choose a download folder") },
                text = { Text("Downloads are saved to a folder you choose. You can change it anytime in Settings.") },
                confirmButton = {
                    TextButton(
                        shape = RoundedCornerShape(Tokens.Radii.md.dp),
                        onClick = { folderPicker.launch(null) },
                    ) { Text("Choose folder") }
                },
                dismissButton = {
                    TextButton(
                        shape = RoundedCornerShape(Tokens.Radii.md.dp),
                        onClick = { folderPromptDismissed = true },
                    ) { Text("Not now") }
                },
            )
        }
    }
}
