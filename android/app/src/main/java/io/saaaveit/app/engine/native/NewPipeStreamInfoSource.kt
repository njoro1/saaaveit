package io.saaaveit.app.engine.native

import android.util.Log
import com.grack.nanojson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeStreamHelper
import org.schabi.newpipe.extractor.services.youtube.protos.video.Xtags
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.Stream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.SubtitlesStream
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.IOException
import org.schabi.newpipe.extractor.downloader.Request as ExtractorRequest
import org.schabi.newpipe.extractor.downloader.Response as ExtractorResponse

/**
 * The only class in the app that imports NewPipeExtractor model types.
 *
 * Upstream is used through the real v0.24.6 API: models live under
 * `org.schabi.newpipe.extractor.stream` and every getter is resolved at compile
 * time. Anything upstream is converted into [RawStreamInfo], the
 * implementation-free snapshot consumed by [ExtractorAdapter]. No live service
 * is contacted here during authoring — extraction happens only when the app is
 * actually used.
 */
@Suppress("TooManyFunctions")
class NewPipeStreamInfoSource(
    private val client: OkHttpClient = OkHttpClient(),
) : StreamInfoSource {
    companion object {
        @Volatile
        private var initialized = false
        private val initLock = Any()
        private const val TAG = "SaaaveitEngine"
        private const val CPN_LENGTH = 16
        private const val CPN_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    }

    /** Bridges NewPipe's abstract downloader to the app's OkHttp client. */
    private inner class Bridge : Downloader() {
        override fun execute(request: ExtractorRequest): ExtractorResponse {
            val url = request.url().orEmpty()
            if (url.isEmpty()) throw IOException("NewPipe request has no URL")

            val method = request.httpMethod().orEmpty().uppercase().ifEmpty { "GET" }
            val builder = Request.Builder().url(url)
            request.headers()?.forEach { (name, values) ->
                values?.forEach { builder.addHeader(name, it) }
            }

            val payload = request.dataToSend()
            when (method) {
                "POST" -> builder.post(payload?.toRequestBody() ?: ByteArray(0).toRequestBody())
                "PUT" -> builder.put(payload?.toRequestBody() ?: ByteArray(0).toRequestBody())
                "PATCH" -> builder.patch(payload?.toRequestBody() ?: ByteArray(0).toRequestBody())
                "DELETE" -> builder.delete(payload?.toRequestBody())
                else -> builder.get()
            }

            client.newCall(builder.build()).execute().use { response ->
                val headers = LinkedHashMap<String, MutableList<String>>()
                response.headers.forEach { (name, value) ->
                    headers.getOrPut(name) { mutableListOf() }.add(value)
                }
                return ExtractorResponse(
                    response.code,
                    response.message,
                    headers,
                    response.body?.string().orEmpty(),
                    response.request.url.toString(),
                )
            }
        }
    }

    override suspend fun fetch(
        url: String,
        cancel: () -> Boolean,
    ): RawStreamInfo =
        withContext(Dispatchers.IO) {
            ensureInitialized()
            if (cancel()) throw InspectionCancelled()

            val info = StreamInfo.getInfo(ServiceList.YouTube, url)
            if (cancel()) throw InspectionCancelled()

            mergeMissingVisionOsStreams(toRaw(info), cancel)
        }

    /**
     * NewPipeExtractor dedupes video streams by container+resolution
     * (`VideoStream.equalStats`), so AV1-in-MP4 itags (394-399) are dropped as
     * "similar" to the H.264 MP4 stream at the same height. Re-fetch the raw
     * VisionOS player response and append any video itags it dropped, with the
     * codec taken from the MIME `codecs=` parameter, and fill in
     * `contentLength` sizes (NewPipe exposes no size getter) for every stream.
     * Best-effort: any failure leaves the NewPipe result untouched.
     */
    private fun mergeMissingVisionOsStreams(
        raw: RawStreamInfo,
        cancel: () -> Boolean,
    ): RawStreamInfo {
        val merged =
            if (raw.videoId.isBlank() || cancel()) {
                null
            } else {
                runCatching { mergeVisionOsFormats(raw) }
                    .onFailure { io.saaaveit.app.util.AppLogger.w(TAG, "VisionOS merge failed", it) }
                    .getOrNull()
            }
        if (merged != null && merged.videoOnlyStreams.size > raw.videoOnlyStreams.size && !cancel()) {
            val restored =
                merged.videoOnlyStreams.map { it.id }.toSet() - raw.videoOnlyStreams.map { it.id }.toSet()
            Log.i(TAG, "VisionOS merge restored ${restored.size} stream(s): ${restored.joinToString(",")}")
        }
        return if (merged == null || cancel()) raw else merged
    }

    private fun mergeVisionOsFormats(raw: RawStreamInfo): RawStreamInfo {
        val cpn = buildString(CPN_LENGTH) { repeat(CPN_LENGTH) { append(CPN_CHARS.random()) } }
        val response =
            YoutubeStreamHelper.getVisionOsPlayerResponse(
                ContentCountry.DEFAULT,
                Localization.DEFAULT,
                raw.videoId,
                cpn,
            )
        val formats =
            response.getObject("streamingData")?.getArray("adaptiveFormats")
                ?: return raw
        val objects = formats.mapNotNull { it as? JsonObject }
        val sizes =
            objects
                .mapNotNull { format ->
                    val itag = format.getInt("itag", 0)
                    // contentLength arrives as a JSON string, not a number.
                    val length =
                        format.getString("contentLength", "").toLongOrNull()
                            ?: format.getLong("contentLength", 0L)
                    if (itag > 0 && length > 0L) itag.toString() to length else null
                }.toMap()

        fun sized(stream: RawStream): RawStream =
            if (stream.sizeBytes == null) stream.copy(sizeBytes = sizes[stream.id]) else stream
        val knownIds = (raw.videoOnlyStreams + raw.videoStreams).mapTo(HashSet()) { it.id }
        val extra = objects.mapNotNull { visionOsStreamOf(it, knownIds) }
        val derivedLanguage = originalCaptionLanguage(response)
        if (derivedLanguage.isNotBlank()) {
            io.saaaveit.app.util.AppLogger.i(TAG, "VisionOS derived original language: $derivedLanguage")
        }
        return raw.copy(
            language = raw.language.ifBlank { derivedLanguage },
            videoStreams = raw.videoStreams.map(::sized),
            videoOnlyStreams = raw.videoOnlyStreams.map(::sized) + extra,
            audioStreams = raw.audioStreams.map(::sized),
        )
    }

    /**
     * Original audio language from the auto-caption track: its vssId is
     * `a.<lang>` while auto-translated tracks look like `a.<src>-<dst>`.
     * NewPipe's YouTube extractor reports no language at all, and VisionOS
     * single-track responses omit audioTrack/xtags metadata.
     */
    @Suppress("CyclomaticComplexMethod", "ReturnCount", "LoopWithTooManyJumpStatements")
    private fun originalCaptionLanguage(response: JsonObject): String {
        val tracks =
            response
                .getObject("captions")
                ?.getObject("playerCaptionsTracklistRenderer")
                ?.getArray("captionTracks")
                ?: return ""
        var firstAsr = ""
        var autoSource = ""
        var firstTranslatable = ""
        for (element in tracks) {
            val track = element as? JsonObject ?: continue
            val code = track.getString("languageCode", "").substringBefore('-').lowercase()
            if (code.isBlank()) continue
            val vssId = track.getString("vssId", "")
            val name = track.getObject("name")?.getString("simpleText").orEmpty()
            if (vssId.endsWith("-orig") || name.contains("Original", ignoreCase = true)) return code
            if (track.getString("kind", "") == "asr" && firstAsr.isBlank()) firstAsr = code
            if (autoSource.isBlank() && vssId.startsWith("a.")) {
                autoSource = vssId.substringAfter("a.").substringBefore('-').lowercase()
            }
            if (firstTranslatable.isBlank() && track.getBoolean("isTranslatable", false)) {
                firstTranslatable = code
            }
        }
        return firstAsr.ifBlank { autoSource }.ifBlank { firstTranslatable }
    }

    private fun visionOsStreamOf(
        format: JsonObject,
        knownIds: Set<String>,
    ): RawStream? {
        val mime = format.getString("mimeType", "")
        val itag = format.getInt("itag", 0)
        val streamUrl = format.getString("url", "")
        val height = format.getString("qualityLabel", "").takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        val usable =
            mime.startsWith("video/") && itag > 0 && itag.toString() !in knownIds &&
                streamUrl.isNotEmpty() && height > 0
        return if (usable) {
            RawStream(
                id = itag.toString(),
                url = streamUrl,
                formatName = codecOfMime(mime),
                suffix = if (mime.contains("webm", true)) "webm" else "mp4",
                height = height,
                fps = format.getInt("fps", 0).takeIf { it > 0 },
                sizeBytes =
                    format.getString("contentLength", "").toLongOrNull()
                        ?: format.getLong("contentLength", 0L).takeIf { it > 0L },
                bitrate = format.getLong("bitrate", 0L),
            )
        } else {
            null
        }
    }

    private fun codecOfMime(mime: String): String =
        when {
            mime.contains("av01", true) || mime.contains("\"av1", true) -> "AV1"
            mime.contains("vp09", true) || mime.contains("vp9", true) || mime.contains("vp8", true) -> "VP9"
            mime.contains("avc1", true) || mime.contains("avc", true) -> "MPEG_4"
            mime.contains("webm", true) -> "VP9"
            else -> "MPEG_4"
        }

    private fun ensureInitialized() {
        if (initialized) return
        synchronized(initLock) {
            if (!initialized) {
                NewPipe.init(Bridge(), Localization.DEFAULT)
                initialized = true
            }
        }
    }

    private fun toRaw(info: StreamInfo): RawStreamInfo =
        RawStreamInfo(
            title = info.name.orEmpty(),
            videoId = info.id.orEmpty(),
            thumbnail = info.thumbnails?.firstOrNull()?.url.orEmpty(),
            duration = info.duration.toInt(),
            uploader = info.uploaderName.orEmpty(),
            language = info.languageInfo?.language.orEmpty(),
            videoStreams =
                info.videoStreams.orEmpty()
                    .map(::videoStreamOf)
                    .filter { it.id.isNotEmpty() && it.url.isNotEmpty() },
            videoOnlyStreams =
                info.videoOnlyStreams.orEmpty()
                    .map(::videoStreamOf)
                    .filter { it.id.isNotEmpty() && it.url.isNotEmpty() },
            audioStreams =
                info.audioStreams.orEmpty()
                    .map(::audioStreamOf)
                    .filter { it.id.isNotEmpty() && it.url.isNotEmpty() },
            manualSubtitles = subtitleListOf(info.subtitles, auto = false),
            autoSubtitles = subtitleListOf(info.subtitles, auto = true),
        )

    private fun videoStreamOf(stream: VideoStream): RawStream =
        rawStreamOf(
            stream = stream,
            height = stream.height,
            fps = stream.fps.takeIf { it > 0 },
            bitrate = stream.bitrate.toLong(),
        )

    private fun audioStreamOf(stream: AudioStream): RawStream {
        // NewPipe only populates locale/track-id from the `audioTrack` object,
        // which single-track responses omit; the format xtags protobuf still
        // carries `lang=` and `acont=` (original/dubbed/...). Parse as fallback.
        val xtags = xtagsOf(stream)
        return rawStreamOf(
            stream = stream,
            height = 0,
            fps = null,
            bitrate = stream.averageBitrate.toLong(),
        ).copy(
            audioTrackId = stream.audioTrackId.orEmpty(),
            audioLocale = stream.audioLocale?.toLanguageTag().orEmpty().ifBlank { xtags["lang"].orEmpty() },
            audioTrackType =
                stream.audioTrackType?.name.orEmpty().ifBlank { xtagsTrackType(xtags["acont"]) },
        )
    }

    private fun xtagsOf(stream: AudioStream): Map<String, String> {
        val raw =
            stream.itagItem?.xtags?.takeIf { it.isNotBlank() }
                ?: Regex("[?&]xtags=([^&]+)")
                    .find(stream.url.orEmpty())
                    ?.groupValues
                    ?.get(1)
                    ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }
                ?: return emptyMap()
        return runCatching {
            Xtags.XTags
                .parseFrom(java.util.Base64.getUrlDecoder().decode(raw))
                .xtagsList
                .associate { it.key to it.value }
        }.getOrDefault(emptyMap())
    }

    private fun xtagsTrackType(acont: String?): String =
        when (acont?.lowercase()) {
            "original" -> "ORIGINAL"
            "dubbed", "dub" -> "DUBBED"
            "descriptive" -> "DESCRIPTIVE"
            "secondary" -> "SECONDARY"
            else -> ""
        }

    private fun rawStreamOf(
        stream: Stream,
        height: Int,
        fps: Int?,
        bitrate: Long,
    ): RawStream {
        val format = stream.format
        return RawStream(
            id = stream.id.orEmpty(),
            url = stream.url.orEmpty(),
            formatName = format?.getName().orEmpty(),
            suffix = format?.getSuffix().orEmpty(),
            height = height,
            fps = fps,
            // Stream exposes no content-length getter in this release.
            sizeBytes = null,
            bitrate = bitrate,
        )
    }

    private fun subtitleListOf(
        streams: List<SubtitlesStream>?,
        auto: Boolean,
    ): List<RawSubtitle> =
        streams.orEmpty()
            .filter { it.isAutoGenerated == auto }
            .map { stream ->
                val code = stream.languageTag.orEmpty()
                val servedName = stream.displayLanguageName.orEmpty()
                val name =
                    if (servedName.isEmpty() || servedName.equals(code, ignoreCase = true)) {
                        LanguageNames.display(code)
                    } else {
                        servedName
                    }
                RawSubtitle(
                    code = code,
                    name = name,
                    url = stream.url.orEmpty(),
                    suffix = stream.getExtension().orEmpty().ifEmpty { "vtt" },
                    autoGenerated = auto,
                )
            }
            .filter { it.code.isNotEmpty() && it.url.isNotEmpty() }
}
