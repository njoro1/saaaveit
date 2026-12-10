package io.saaaveit.app.ui.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.saaaveit.app.domain.model.JobKind
import java.io.File
import javax.inject.Inject

/**
 * What a history entry asks the host to replay on the Download screen.
 *
 * Desktop `redownload(index)` navigates to Download, inspects the saved URL and
 * then queues the recorded kind. The Navigation host (workstream C) collects
 * [LibraryViewModel.redownloadRequests] and forwards the request to the
 * Download destination. `detail` is the recorded format label or subtitle
 * track label; no bare language code is ever used as a selection.
 */
data class RedownloadRequest(
    val url: String,
    val kind: String,
    val detail: String,
    val name: String,
) {
    val isSubtitle: Boolean get() = kind == JobKind.SUBTITLE.wireValue
}

/**
 * Platform ports used by the Library. Kept as an interface so the W4 suites
 * can drive the ViewModel with a recording fake — no device, no real ContentResolver.
 */
interface LibraryActions {
    /** Launch the saved content URI with ACTION_VIEW. False when it cannot launch. */
    fun open(uri: String): Boolean

    /** Reveal the containing SAF document/folder. False when there is no parent. */
    fun reveal(uri: String): Boolean

    /** Copy the exact content URI (desktop "Copy path" becomes "Copy URI" on SAF). */
    fun copyUri(uri: String)

    /** Open the chosen SAF tree; false when no tree has been chosen. */
    fun openDownloadFolder(treeUri: String): Boolean

    /** Local cached thumbnail path (`filesDir/thumbs/<id>.png`), never a remote URL. */
    fun thumbnail(
        videoId: String,
        remoteUrl: String,
    ): String

    /** Probe whether the saved document still exists on disk. */
    fun exists(uri: String): Boolean
}

class AndroidLibraryActions
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : LibraryActions {
        override fun open(uri: String): Boolean =
            try {
                val parsed = Uri.parse(uri)
                val type = context.contentResolver.getType(parsed) ?: "*/*"
                val intent =
                    Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(parsed, type)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }

        override fun reveal(uri: String): Boolean {
            val parent = parentOf(Uri.parse(uri)) ?: return false
            return try {
                val intent =
                    Intent(Intent.ACTION_VIEW, parent).apply {
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        override fun copyUri(uri: String) {
            val clipboard = ContextCompat.getSystemService(context, android.content.ClipboardManager::class.java)
            if (clipboard == null) {
                toast("Couldn't copy the URI.")
                return
            }
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Saaaveit URI", uri))
            toast("URI copied.")
        }

        override fun openDownloadFolder(treeUri: String): Boolean {
            if (treeUri.isBlank()) return false
            return try {
                val tree = Uri.parse(treeUri)
                // ACTION_VIEW on the raw tree URI opens nothing on many ROMs;
                // address the tree's root document with the directory type.
                val document =
                    DocumentsContract.buildDocumentUriUsingTree(
                        tree,
                        DocumentsContract.getTreeDocumentId(tree),
                    )
                val intent =
                    Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(document, "vnd.android.document/directory")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        override fun thumbnail(
            videoId: String,
            remoteUrl: String,
        ): String {
            if (videoId.isBlank()) return ""
            val cached = File(context.filesDir, "thumbs/$videoId.png")
            return if (cached.isFile) cached.absolutePath else ""
        }

        override fun exists(uri: String): Boolean =
            try {
                val descriptor = context.contentResolver.openAssetFileDescriptor(Uri.parse(uri), "r")
                if (descriptor == null) {
                    false
                } else {
                    descriptor.use { true }
                }
            } catch (_: Exception) {
                false
            }

        private fun parentOf(uri: Uri): Uri? {
            if (!DocumentsContract.isDocumentUri(context, uri)) return null
            val documentId = DocumentsContract.getDocumentId(uri)
            val parentId =
                when {
                    documentId.startsWith("raw:") -> documentId.removePrefix("raw:").substringBeforeLast('/', "")
                    else -> documentId.substringBeforeLast('/', "")
                }
            if (parentId.isBlank()) return null
            return try {
                DocumentsContract.buildDocumentUri(uri.authority, parentId)
            } catch (_: Exception) {
                null
            }
        }

        private fun toast(message: String) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
