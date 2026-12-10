package io.saaaveit.app.work

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject

/**
 * SAF operations as strings, so [SafCopy] is a plain class that can be tested
 * with a JVM fake. The Android implementation is the only place that parses a
 * tree URI or holds a `ContentResolver`.
 */
interface SafOperations {
    fun hasWritePermission(treeUri: String): Boolean

    fun createDocument(
        treeUri: String,
        mimeType: String,
        displayName: String,
    ): String?

    fun writeDocument(
        documentUri: String,
        source: InputStream,
    ): Long

    fun deleteDocument(documentUri: String): Boolean
}

class AndroidSafOperations
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : SafOperations {
        private val resolver: ContentResolver get() = context.contentResolver

        override fun hasWritePermission(treeUri: String): Boolean =
            resolver.persistedUriPermissions.any { permission ->
                permission.uri.toString() == treeUri &&
                    permission.isReadPermission && permission.isWritePermission
            }

        @Suppress("TooGenericExceptionCaught")
        override fun createDocument(
            treeUri: String,
            mimeType: String,
            displayName: String,
        ): String? {
            val tree = Uri.parse(treeUri)
            val parent =
                try {
                    val documentId = DocumentsContract.getTreeDocumentId(tree) ?: return null
                    DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
                } catch (error: Exception) {
                    return null
                } ?: return null
            return try {
                DocumentsContract.createDocument(resolver, parent, mimeType, displayName)?.toString()
            } catch (error: Exception) {
                null
            }
        }

        override fun writeDocument(
            documentUri: String,
            source: InputStream,
        ): Long {
            val output =
                resolver.openOutputStream(Uri.parse(documentUri), "w")
                    ?: throw IOException("The save folder refused to open the document for writing")
            return output.use { stream ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = source.read(buffer)
                    if (read < 0) break
                    stream.write(buffer, 0, read)
                    total += read
                }
                total
            }
        }

        override fun deleteDocument(documentUri: String): Boolean =
            try {
                DocumentsContract.deleteDocument(resolver, Uri.parse(documentUri))
            } catch (error: Exception) {
                false
            }
    }

data class SafCopyRequest(
    /** Real filesystem file produced by the engine in app-private staging. */
    val stagedFile: File,
    /** Persisted SAF tree URI from settings / `DownloadJobEntity.saveTreeUri`. */
    val treeUri: String,
    val displayName: String,
    val mimeType: String,
    val deleteSourceOnSuccess: Boolean = true,
)

sealed class SafCopyResult {
    data class Saved(val uri: String, val sizeBytes: Long) : SafCopyResult()

    /** Transient I/O problem: the leg failed but no re-pick is needed. */
    data class Failed(val message: String) : SafCopyResult()

    /** Persisted URI permission is gone; the UI must re-pick the folder. */
    data class NeedsRepick(val message: String) : SafCopyResult()
}

/**
 * Stage -> SAF final copy (plan §6.4). A failed copy never leaves a partial
 * document behind and always cleans the staged file; a lost permission is
 * surfaced as [SafCopyResult.NeedsRepick] rather than a generic I/O error.
 */
class SafCopy
    @Inject
    constructor(
        private val operations: SafOperations,
        @IoDispatcher private val io: CoroutineDispatcher,
    ) {
        @Suppress("TooGenericExceptionCaught")
        suspend fun copy(request: SafCopyRequest): SafCopyResult =
            withContext(io) {
                if (request.treeUri.isBlank()) {
                    return@withContext SafCopyResult.NeedsRepick("No save folder is selected. Choose a download folder and try again.")
                }
                if (!operations.hasWritePermission(request.treeUri)) {
                    return@withContext SafCopyResult.NeedsRepick(
                        "The saved folder permission has expired. Choose the download folder again.",
                    )
                }
                if (!request.stagedFile.isFile) {
                    request.stagedFile.delete()
                    return@withContext SafCopyResult.Failed("The downloaded file disappeared before it could be saved.")
                }

                val name = sanitize(request.displayName)
                val document =
                    try {
                        operations.createDocument(request.treeUri, request.mimeType, name)
                    } catch (security: SecurityException) {
                        return@withContext SafCopyResult.NeedsRepick("The save folder refused the write. Choose the download folder again.")
                    } catch (error: Exception) {
                        request.stagedFile.delete()
                        return@withContext SafCopyResult.Failed(error.message ?: "Could not create the document in the save folder.")
                    } ?: run {
                        request.stagedFile.delete()
                        return@withContext SafCopyResult.Failed("Could not create the document in the save folder.")
                    }

                try {
                    val written =
                        request.stagedFile.inputStream().use { source ->
                            operations.writeDocument(document, source)
                        }
                    if (request.deleteSourceOnSuccess) request.stagedFile.delete()
                    SafCopyResult.Saved(document, written)
                } catch (security: SecurityException) {
                    discard(document, request.stagedFile)
                    SafCopyResult.NeedsRepick("The save folder permission expired during the copy. Choose the download folder again.")
                } catch (error: Exception) {
                    discard(document, request.stagedFile)
                    SafCopyResult.Failed(error.message ?: "Could not write the file to the save folder.")
                }
            }

        private fun discard(
            documentUri: String,
            stagedFile: File,
        ) {
            try {
                operations.deleteDocument(documentUri)
            } catch (error: Exception) {
                // Best effort: cleanup continues even if the provider rejects it.
            }
            stagedFile.delete()
        }

        companion object {
            /** Written to `DownloadJobEntity.error` so UI/retry can detect re-pick. */
            const val REPICK_REQUIRED = "saf_repick_required"

            private val BAD_NAME = Regex("[\\\\/:*?\"<>|]")

            fun sanitize(displayName: String): String = BAD_NAME.replace(displayName.trim(), "_").ifEmpty { "download" }

            fun mimeTypeFor(fileName: String): String =
                when (
                    fileName.substringAfterLast('.', "").lowercase()
                ) {
                    "mp4", "m4v" -> "video/mp4"
                    "webm" -> "video/webm"
                    "3gp" -> "video/3gpp"
                    "srt" -> "application/x-subrip"
                    "vtt" -> "text/vtt"
                    else -> "application/octet-stream"
                }
        }
    }
