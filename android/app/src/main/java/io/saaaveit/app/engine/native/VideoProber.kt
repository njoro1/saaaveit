package io.saaaveit.app.engine.native

import android.media.MediaMetadataRetriever
import io.saaaveit.app.domain.model.VideoProbe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/**
 * Best-effort post-download codec/height check for the desktop-style `[warn]`
 * mismatch notice. `null` means "could not probe", never "bad file".
 *
 * [MediaMetadataRetriever] is primary; bundled ffprobe is the fallback when a
 * platform retriever cannot open the staged file.
 */
class VideoProber(
    private val ffmpegDir: String = "",
) {
    fun probe(path: String): VideoProbe? = fromRetriever(path) ?: fromFfprobe(path)

    private fun fromRetriever(path: String): VideoProbe? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            // The platform retriever has no METADATA_KEY_VIDEO_CODEC; its MIME
            // tag is the only codec hint it exposes (e.g. "video/avc", "video/av01").
            val mime =
                retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                    .orEmpty()
            val height =
                retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0
            VideoProbe(codecFromMetadata(mime), height)
        } catch (_: Throwable) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
                // Best effort only.
            }
        }
    }

    private fun fromFfprobe(path: String): VideoProbe? {
        if (ffmpegDir.isBlank()) return null
        val name =
            if (System.getProperty("os.name").contains("win", true)) {
                "ffprobe.exe"
            } else {
                "ffprobe"
            }
        val binary = File(ffmpegDir, name)
        if (!binary.isFile) return null
        return try {
            val command =
                listOf(
                    binary.absolutePath,
                    "-v", "error",
                    "-select_streams", "v:0",
                    "-show_entries", "stream=codec_name,height",
                    "-of", "json",
                    path,
                )
            val process = ProcessBuilder(command).directory(File(ffmpegDir)).start()
            val output =
                process.inputStream.use {
                    String(it.readBytes(), StandardCharsets.UTF_8)
                }
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return null
            }
            val streams =
                Json.parseToJsonElement(output).jsonObject["streams"]?.jsonArray
                    ?: return null
            val first = streams.firstOrNull()?.jsonObject ?: return null
            val codec = first["codec_name"]?.jsonPrimitive?.content.orEmpty()
            val height = first["height"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
            VideoProbe(normalizeCodec(codec), height)
        } catch (_: Throwable) {
            null
        }
    }

    /** Maps the retriever's MIME tag to the codec family used by the DTOs. */
    private fun codecFromMetadata(mime: String): String =
        when {
            mime.contains("av01", true) || mime.contains("av1", true) -> "av1"
            mime.contains("vp9", true) -> "vp9"
            mime.contains("avc", true) || mime.contains("h264", true) -> "h264"
            else -> ""
        }

    private fun normalizeCodec(codec: String): String =
        when {
            codec.contains("av1", true) -> "av1"
            codec.contains("vp9", true) -> "vp9"
            codec.contains("264", true) || codec.contains("avc", true) -> "h264"
            else -> codec
        }
}
