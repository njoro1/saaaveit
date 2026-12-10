package io.saaaveit.app.engine.native

import io.saaaveit.app.domain.model.FormatOption
import io.saaaveit.app.domain.model.InspectionResult
import io.saaaveit.app.domain.model.SubtitleKind
import io.saaaveit.app.domain.model.SubtitleTrack
import java.util.Locale

/**
 * Maps a [RawStreamInfo] snapshot into the frozen [InspectionResult] DTOs.
 *
 * Behaviour mirrors the recorded desktop payloads: a synthesised Best row
 * first, then height descending and AV1 → VP9 → H.264; manual subtitles before
 * auto, each group sorted by code, `live_chat` excluded, and an original
 * (base-language) track preselected when one exists.
 */
class ExtractorAdapter {
    fun map(
        raw: RawStreamInfo,
        cancel: () -> Boolean,
    ): InspectionResult {
        if (cancel()) throw InspectionCancelled()

        // Original-language audio first: highest-bitrate selection grabs dubs.
        val bestAudio = originalAudioStream(raw.audioStreams, raw.language)
        val effectiveLanguage =
            raw.language
                .ifBlank {
                    bestAudio
                        ?.audioLocale
                        ?.substringBefore('-')
                        ?.substringBefore('_')
                        ?.lowercase()
                        .orEmpty()
                }.ifBlank {
                    bestAudio
                        ?.audioTrackId
                        ?.substringBefore('.')
                        ?.substringBefore('-')
                        ?.lowercase()
                        .orEmpty()
                }
        val rows = mutableListOf<FormatOption>(bestRow())

        for (stream in raw.videoStreams) {
            if (cancel()) throw InspectionCancelled()
            rows.add(muxedRow(stream))
        }
        for (stream in raw.videoOnlyStreams) {
            if (cancel()) throw InspectionCancelled()
            if (bestAudio != null) rows.add(mergedRow(stream, bestAudio))
        }

        val formats = sortedRows(rows)
        val codecs = codecPreference(formats)
        val resolutions =
            formats
                .filter { it.key != FormatKey.BEST && it.height > 0 }
                .map { it.height }
                .distinct()
                .sortedDescending()

        val tracks = subtitleTracks(raw, effectiveLanguage, cancel)
        val defaultTrack =
            tracks.firstOrNull { it.isOriginal && it.kind == SubtitleKind.MANUAL }
                ?: tracks.firstOrNull { it.isOriginal }
                ?: tracks.firstOrNull { it.kind == SubtitleKind.MANUAL }

        if (cancel()) throw InspectionCancelled()
        return InspectionResult(
            title = raw.title,
            videoId = raw.videoId,
            thumbnail = raw.thumbnail,
            duration = raw.duration.coerceAtLeast(0),
            uploader = raw.uploader,
            language = effectiveLanguage,
            codecs = codecs,
            resolutions = resolutions,
            formats = formats,
            subtitleTracks = tracks,
            defaultSubtitleTrack = defaultTrack,
        )
    }

    private fun bestRow() =
        FormatOption(
            key = FormatKey.BEST,
            codec = "best",
            height = 0,
            ext = "",
            fps = null,
            sizeBytes = null,
            mergeRequired = false,
            label = "Best available (any codec)",
        )

    private fun muxedRow(stream: RawStream): FormatOption {
        val codec = codecFamily(stream.formatName)
        val ext = containerOf(stream)
        return FormatOption(
            key = FormatKey.muxed(stream.id),
            codec = codec,
            height = stream.height,
            ext = ext,
            fps = stream.fps?.takeIf { it > 0 },
            sizeBytes = stream.sizeBytes,
            mergeRequired = false,
            label = label(stream.height, codec, ext, stream.fps, merge = false),
        )
    }

    private fun mergedRow(
        video: RawStream,
        audio: RawStream,
    ): FormatOption {
        val codec = codecFamily(video.formatName)
        val ext = containerOf(video)
        val size =
            if (video.sizeBytes == null && audio.sizeBytes == null) {
                null
            } else {
                (video.sizeBytes ?: 0) + (audio.sizeBytes ?: 0)
            }
        return FormatOption(
            key = FormatKey.merged(video.id, audio.id),
            codec = codec,
            height = video.height,
            ext = ext,
            fps = video.fps?.takeIf { it > 0 },
            sizeBytes = size,
            mergeRequired = true,
            label = label(video.height, codec, ext, video.fps, merge = true),
        )
    }

    private fun sortedRows(rows: List<FormatOption>): List<FormatOption> =
        rows.sortedWith(
            compareBy<FormatOption> { if (it.key == FormatKey.BEST) -1 else 0 }
                .thenByDescending { it.height }
                .thenBy { codecRank(it.codec) }
                .thenBy { it.key },
        )

    private fun codecPreference(formats: List<FormatOption>): List<String> {
        val present =
            formats
                .filter { it.key != FormatKey.BEST && it.codec.isNotEmpty() }
                .map { it.codec }
                .toSet()
        val preferred = listOf("av1", "vp9", "h264").filter { it in present }
        val extra = (present - preferred.toSet()).sorted()
        return preferred + extra
    }

    private fun subtitleTracks(
        raw: RawStreamInfo,
        language: String,
        cancel: () -> Boolean,
    ): List<SubtitleTrack> {
        val manual =
            raw.manualSubtitles
                .filterNot { isLiveChat(it.code, it.name) }
                .sortedBy { it.code.lowercase(Locale.ROOT) }
                .map { toTrack(it, SubtitleKind.MANUAL, language) }
        if (cancel()) throw InspectionCancelled()
        val auto =
            raw.autoSubtitles
                .filterNot { isLiveChat(it.code, it.name) }
                .sortedBy { it.code.lowercase(Locale.ROOT) }
                .map { toTrack(it, SubtitleKind.AUTO, language) }
        return manual + auto
    }

    private fun toTrack(
        subtitle: RawSubtitle,
        kind: SubtitleKind,
        language: String,
    ): SubtitleTrack {
        val name = subtitle.name.ifEmpty { LanguageNames.display(subtitle.code) }
        return SubtitleTrack(
            code = subtitle.code,
            name = name,
            kind = kind,
            label = "$name · ${kind.wireValue}",
            isOriginal = isOriginal(subtitle.code, language),
        )
    }

    private fun isLiveChat(
        code: String,
        name: String,
    ): Boolean {
        val value = "$code $name"
        return value.contains("live_chat", true) || value.contains("live chat", true)
    }

    private fun isOriginal(
        code: String,
        language: String,
    ): Boolean {
        val trackBase = code.substringBefore("-").lowercase(Locale.ROOT)
        val videoBase = language.substringBefore("-").lowercase(Locale.ROOT)
        return videoBase.isNotEmpty() && trackBase == videoBase
    }

    private fun codecFamily(formatName: String): String =
        when {
            formatName.contains("av1", true) || formatName.contains("av01", true) -> "av1"
            formatName.contains("vp9", true) -> "vp9"
            formatName.contains("vp8", true) -> "vp9" // treat vp8 as vp9 family for display/filtering
            formatName.contains("h264", true) ||
                formatName.contains("avc", true) ||
                formatName.contains("mpeg_4", true) ||
                formatName.contains("mpeg-4", true) ||
                formatName.contains("mp4", true) -> "h264"
            formatName.contains("webm", true) -> "vp9" // common for YouTube webm video (vp9/vp8)
            else -> ""
        }

    private fun codecRank(codec: String): Int =
        when (codec) {
            "av1" -> 0
            "vp9" -> 1
            "h264" -> 2
            FormatKey.BEST -> -1
            else -> 3
        }

    private fun containerOf(stream: RawStream): String {
        if (stream.suffix.isNotEmpty()) return stream.suffix.lowercase(Locale.ROOT)
        val name = stream.formatName
        return when {
            name.contains("mp4", true) || name.contains("mpeg_4", true) -> "mp4"
            name.contains("webm", true) -> "webm"
            else -> ""
        }
    }

    private fun label(
        height: Int,
        codec: String,
        ext: String,
        fps: Int?,
        merge: Boolean,
    ): String {
        val parts = mutableListOf<String>()
        if (height > 0) parts.add("${height}p")
        if (codec.isNotEmpty() && codec != FormatKey.BEST) parts.add(codecLabel(codec))
        if (ext.isNotEmpty()) parts.add(ext)
        if (fps != null && fps > 0) parts.add("${fps}fps")
        val base = parts.joinToString(" · ")
        return if (merge) "$base · video + audio merge" else base
    }

    private fun codecLabel(codec: String): String =
        when (codec) {
            "av1" -> "AV1"
            "vp9" -> "VP9"
            "h264" -> "H.264"
            else -> codec.uppercase(Locale.ROOT)
        }
}
