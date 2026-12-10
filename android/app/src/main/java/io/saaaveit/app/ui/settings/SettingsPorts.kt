package io.saaaveit.app.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.saaaveit.app.engine.MediaEngine
import io.saaaveit.app.engine.native.BundledFfmpeg
import io.saaaveit.app.ui.theme.Tokens
import java.io.File
import java.util.Optional
import javax.inject.Inject

/** Three live readiness checks as the frozen StatusMark vocabulary. */
data class SettingsProbe(
    val extractor: Tokens.StatusMarkState,
    val ffmpeg: Tokens.StatusMarkState,
    val folder: Tokens.StatusMarkState,
)

/**
 * Platform ports for the Settings screen. Tests supply a fake; W4 runs against
 * this Android implementation without a device during W0–W3.
 */
interface SettingsSystem {
    fun appFolder(): String

    fun settingsStorePath(): String

    fun logPath(): String

    fun readLog(): String

    fun logCounts(): Pair<Int, Int>

    fun probe(): SettingsProbe

    fun engineVersion(): String

    fun persistFolderPermission(uriString: String): Boolean

    fun openDownloadFolder(uriString: String): Boolean

    /** ACTION_SEND of the rolling log; no FileProvider/manifest change needed. */
    fun exportLog(
        text: String,
        fileName: String,
    ): Boolean
}

class AndroidSettingsSystem
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        /** Optional until workstream A installs its MediaEngine binding. */
        private val engine: Optional<MediaEngine>,
    ) : SettingsSystem {
        private val logFile: File get() = File(context.filesDir, "saaaveit.log")

        override fun appFolder(): String = context.filesDir.absolutePath

        override fun settingsStorePath(): String = File(context.filesDir, "datastore/settings.preferences_pb").absolutePath

        override fun logPath(): String = logFile.absolutePath

        override fun readLog(): String =
            try {
                if (logFile.isFile) logFile.readText() else "No log entries yet."
            } catch (_: Exception) {
                "Couldn't read the log file."
            }

        override fun logCounts(): Pair<Int, Int> {
            val lines = readLog().lineSequence()
            val errors = lines.count { it.contains("ERROR", ignoreCase = true) }
            val warnings = readLog().lineSequence().count { it.contains("WARN", ignoreCase = true) }
            return errors to warnings
        }

        override fun probe(): SettingsProbe {
            val extractor =
                if (engineVersion().isNotBlank()) {
                    Tokens.StatusMarkState.OK
                } else {
                    Tokens.StatusMarkState.TODO
                }
            val ffmpegDir =
                System.getProperty("saaaveit.ffmpeg.dir")
                    ?: BundledFfmpeg.directory(context).absolutePath
            val ffmpegFound = File(ffmpegDir, "ffmpeg").isFile
            val ffmpeg = if (ffmpegFound) Tokens.StatusMarkState.OK else Tokens.StatusMarkState.UNCHECKED
            val folder =
                if (context.contentResolver.persistedUriPermissions.isNotEmpty()) {
                    Tokens.StatusMarkState.OK
                } else {
                    Tokens.StatusMarkState.UNCHECKED
                }
            return SettingsProbe(extractor, ffmpeg, folder)
        }

        override fun engineVersion(): String = engine.orElse(null)?.version().orEmpty()

        override fun persistFolderPermission(uriString: String): Boolean =
            try {
                val uri = Uri.parse(uriString)
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                val alreadyHeld = context.contentResolver.persistedUriPermissions.any { it.uri == uri }
                if (!alreadyHeld) context.contentResolver.takePersistableUriPermission(uri, flags)
                context.contentResolver.persistedUriPermissions.any { it.uri == uri }
            } catch (_: Exception) {
                false
            }

        override fun openDownloadFolder(uriString: String): Boolean {
            if (uriString.isBlank()) return false
            return try {
                val intent =
                    Intent(Intent.ACTION_VIEW, Uri.parse(uriString)).apply {
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        override fun exportLog(
            text: String,
            fileName: String,
        ): Boolean =
            try {
                val intent =
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, fileName)
                        putExtra(Intent.EXTRA_TEXT, text)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                val chooser = Intent.createChooser(intent, "Export log")
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ContextCompat.startActivity(context, chooser, null)
                true
            } catch (_: Exception) {
                Toast.makeText(context, "Couldn't export the log.", Toast.LENGTH_SHORT).show()
                false
            }
    }
