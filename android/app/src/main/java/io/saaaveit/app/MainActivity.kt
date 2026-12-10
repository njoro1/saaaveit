package io.saaaveit.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.data.repository.PreferencesRepository
import io.saaaveit.app.engine.MediaEngine
import io.saaaveit.app.ui.download.DownloadJobController
import javax.inject.Inject

/** The one host: Hilt supplies the engine, repositories and queue controller. */
@AndroidEntryPoint
open class MainActivity : ComponentActivity() {
    @Inject lateinit var engine: MediaEngine

    @Inject lateinit var preferences: PreferencesRepository

    @Inject lateinit var jobs: DownloadRepository

    @Inject lateinit var controller: DownloadJobController

    private var shareRequest by mutableStateOf<ShareRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Download progress/completion notifications need the runtime
        // permission on API 33+; ask once at startup rather than never.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
        handleShareIntent(intent)
        setContent {
            SaaaveitApp(
                engine,
                preferences,
                jobs,
                controller,
                shareRequest = shareRequest,
                onShareConsumed = { shareRequest = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    /**
     * Share-sheet entry points (activity aliases in the manifest):
     * `.ShareOpenActivity` ("Download") prefills the link for manual choices;
     * `.ShareQuickActivity` ("Quick download") also starts the download with
     * the remembered format/folder/subtitle settings. The shared text usually
     * contains a title plus the URL, so the first http(s) token wins.
     */
    private fun handleShareIntent(intent: Intent?) {
        val action = intent?.action
        val raw =
            when (action) {
                Intent.ACTION_SEND -> intent?.getStringExtra(Intent.EXTRA_TEXT)
                Intent.ACTION_SEND_MULTIPLE -> intent?.getStringArrayListExtra(Intent.EXTRA_TEXT)?.firstOrNull()
                else -> null
            } ?: intent?.dataString
        val url =
            raw
                ?.let { text ->
                    Regex("https?://\\S+")
                        .find(text)
                        ?.value
                        ?.trimEnd(')', ']', ',', '"', '\'')
                        ?: text.trim()
                }?.takeIf { it.isNotBlank() }
        if (url != null) {
            // Subclass identity survives delivery to a running instance;
            // an alias's component does not (it resolves to the target).
            val quick =
                this is ShareQuickActivity ||
                    intent?.component?.className?.endsWith(SHARE_QUICK_CLASS) == true
            io.saaaveit.app.util.AppLogger.i(
                "SaaaveitShare",
                "share url=$url quick=$quick via=${intent?.component?.className}",
            )
            shareRequest = ShareRequest(url = url, quickDownload = quick)
        }
    }

    private companion object {
        const val SHARE_QUICK_CLASS = "ShareQuickActivity"
    }
}

/** Share-sheet entry: "Download" — opens the app with the link prefilled. */
class ShareOpenActivity : MainActivity()

/** Share-sheet entry: "Quick download" — also starts downloading immediately. */
class ShareQuickActivity : MainActivity()
