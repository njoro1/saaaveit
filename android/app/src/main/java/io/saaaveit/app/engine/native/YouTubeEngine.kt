package io.saaaveit.app.engine.native
import io.saaaveit.app.domain.model.InspectionResult
import io.saaaveit.app.domain.model.LegResult
import io.saaaveit.app.domain.model.SubtitleKind
import io.saaaveit.app.domain.model.SubtitleRequest
import io.saaaveit.app.domain.model.VideoProbe
import io.saaaveit.app.domain.model.VideoRequest
import io.saaaveit.app.engine.MediaEngine
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException

/**
 * The real [MediaEngine] implementation: NewPipeExtractor for metadata,
 * OkHttp for transfers, ffmpeg for `-c copy` muxing.
 *
 * Every public method converts internal control-flow exceptions into the
 * frozen outcomes. Nothing in the UI, data or worker layers imports this
 * class; they depend on [MediaEngine] and the shared domain DTOs only.
 */
@Suppress("TooManyFunctions")
class YouTubeEngine(
    private val source: StreamInfoSource = NewPipeStreamInfoSource(),
    private val adapter: ExtractorAdapter = ExtractorAdapter(),
    private val downloader: MediaDownloader = MediaDownloader(),
    private val subtitleFetcher: SubtitleFetcher = SubtitleFetcher(downloader),
    private val merger: Merger = Merger(),
    private val ffmpegDir: String = "",
) : MediaEngine {
    private val prober by lazy { VideoProber(ffmpegDir) }

    private companion object {
        const val VIDEO_WEIGHT = 80
        const val AUDIO_WEIGHT = 12
        const val MAX_DOWNLOAD_PERCENT = 92
        const val PERCENT_BASE = 100

        fun percentOf(
            read: Long,
            total: Long?,
        ): Int =
            if (total != null && total > 0) {
                (read * PERCENT_BASE / total).toInt().coerceIn(0, PERCENT_BASE)
            } else {
                0
            }
    }

    override suspend fun inspect(
        url: String,
        cancel: () -> Boolean,
    ): InspectionResult {
        return try {
            val raw = source.fetch(url, cancel)
            // Desktop stale-result rule: never publish after cancellation.
            if (cancel()) throw InspectionCancelled()
            adapter.map(raw, cancel)
        } catch (e: EngineCancelled) {
            throw InspectionCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            io.saaaveit.app.util.AppLogger.e("SaaaveitEngine", "inspect failed for $url", t)
            val code = ErrorMapper.classify(t)
            throw InspectionFailureException(code, ErrorMapper.failureFor(code).detail)
        }
    }

    override suspend fun downloadVideo(
        req: VideoRequest,
        onLine: (String) -> Unit,
        onPercent: (Int) -> Unit,
        cancel: () -> Boolean,
    ): LegResult =
        try {
            val parsed = FormatKey.parse(req.formatKey)
            if (parsed == null && req.formatKey != FormatKey.BEST) {
                throw BadFormatException("Unknown format key: ${req.formatKey}")
            }
            onLine("[info] Resolving streams for ${req.url}")
            val raw = source.fetch(req.url, cancel)
            if (cancel()) throw EngineCancelled()

            val pair = resolveStreams(raw, parsed)
            val staging = File(req.stagingDir)
            val videoFile = File(staging, "${req.outBaseName}.video.${extOf(pair.video)}")
            val expectedHeightPx = heightFromExpect(req.expectJson)

            val output =
                if (pair.audio != null) {
                    downloadPair(pair, staging, req.outBaseName, onLine, onPercent, cancel)
                } else {
                    downloader.download(
                        url = pair.video.url,
                        dest = videoFile,
                        cancel = cancel,
                        onProgress = { read, total -> onPercent(percentOf(read, total)) },
                        onLine = onLine,
                    )
                    if (cancel()) throw EngineCancelled()
                    videoFile
                }

            onPercent(100)
            warnOnMismatch(output, expectedHeightPx, onLine)
            LegResult.Ok(output.absolutePath)
        } catch (e: EngineCancelled) {
            LegResult.Cancelled
        } catch (e: CancellationException) {
            LegResult.Cancelled
        } catch (t: Throwable) {
            io.saaaveit.app.util.AppLogger.e("SaaaveitEngine", "video download failed for ${req.url}", t)
            ErrorMapper.map(t)
        }

    /**
     * Downloads the video and audio legs concurrently under one shared
     * connection gate, then muxes them. Parallel legs remove the serial
     * audio wait; the gate caps total googlevideo connections at the same
     * budget a single segmented leg would use on its own.
     */
    @Suppress("LongParameterList")
    private suspend fun downloadPair(
        pair: StreamPair,
        staging: File,
        outBaseName: String,
        onLine: (String) -> Unit,
        onPercent: (Int) -> Unit,
        cancel: () -> Boolean,
    ): File {
        val audio = checkNotNull(pair.audio)
        val videoFile = File(staging, "$outBaseName.video.${extOf(pair.video)}")
        val audioFile = File(staging, "$outBaseName.audio.${extOf(audio)}")
        val gate = MediaDownloader.newConnectionGate()
        val progress = CombinedLegProgress(pair.video.sizeBytes, audio.sizeBytes, onPercent)
        coroutineScope {
            val videoJob = async {
                downloader.download(
                    url = pair.video.url,
                    dest = videoFile,
                    cancel = cancel,
                    onProgress = progress::onVideo,
                    onLine = onLine,
                    gate = gate,
                )
            }
            val audioJob = async {
                downloader.download(
                    url = audio.url,
                    dest = audioFile,
                    cancel = cancel,
                    onProgress = progress::onAudio,
                    onLine = onLine,
                    gate = gate,
                )
            }
            awaitAll(videoJob, audioJob)
        }
        if (cancel()) throw EngineCancelled()
        val merged = File(staging, "$outBaseName.mp4")
        merger.merge(videoFile, audioFile, merged, ffmpegDir, cancel, onLine)
        if (!videoFile.delete()) videoFile.deleteOnExit()
        if (!audioFile.delete()) audioFile.deleteOnExit()
        return merged
    }

    /**
     * Merges progress from the parallel legs into one monotonic percent,
     * capped at 92 (the remaining points are the ffmpeg merge + finish).
     * Byte-weighted when both expected sizes are known; otherwise the
     * historic 80/12 percent split.
     */
    private class CombinedLegProgress(
        private val videoTotal: Long?,
        private val audioTotal: Long?,
        private val onPercent: (Int) -> Unit,
    ) {
        private val videoBytes = AtomicLong(0)
        private val audioBytes = AtomicLong(0)
        private val videoPct = AtomicInteger(0)
        private val audioPct = AtomicInteger(0)
        private val emitted = AtomicInteger(0)

        fun onVideo(
            read: Long,
            total: Long?,
        ) = update(true, read, total)

        fun onAudio(
            read: Long,
            total: Long?,
        ) = update(false, read, total)

        private fun update(
            video: Boolean,
            read: Long,
            total: Long?,
        ) {
            if (video) {
                videoBytes.set(maxOf(read, 0))
                videoPct.set(percentOf(read, total))
            } else {
                audioBytes.set(maxOf(read, 0))
                audioPct.set(percentOf(read, total))
            }
            emit(computePercent())
        }

        private fun computePercent(): Int {
            val vTotal = videoTotal
            val aTotal = audioTotal
            val totalAll = (vTotal ?: 0) + (aTotal ?: 0)
            if (vTotal != null && aTotal != null && totalAll > 0) {
                val done = videoBytes.get() + audioBytes.get()
                return (done * PERCENT_BASE / totalAll).toInt()
            }
            return videoPct.get() * VIDEO_WEIGHT / PERCENT_BASE +
                audioPct.get() * AUDIO_WEIGHT / PERCENT_BASE
        }

        private fun emit(percent: Int) {
            val capped = percent.coerceIn(0, MAX_DOWNLOAD_PERCENT)
            while (true) {
                val current = emitted.get()
                if (capped <= current) return
                if (emitted.compareAndSet(current, capped)) {
                    onPercent(capped)
                    return
                }
            }
        }
    }

    override suspend fun downloadSubtitle(
        req: SubtitleRequest,
        onLine: (String) -> Unit,
        cancel: () -> Boolean,
    ): LegResult =
        try {
            onLine("[subtitle] Fetching ${req.code} (${req.kind.wireValue}) for ${req.url}")
            val raw = source.fetch(req.url, cancel)
            if (cancel()) throw EngineCancelled()

            val candidates =
                if (req.kind == SubtitleKind.AUTO) {
                    raw.autoSubtitles
                } else {
                    raw.manualSubtitles
                }
            val track =
                candidates.firstOrNull { it.code.equals(req.code, ignoreCase = true) }
                    ?: throw BadFormatException(
                        "Subtitle track ${req.code}/${req.kind.wireValue} is not served for this video",
                    )
            val path =
                subtitleFetcher.fetch(
                    url = track.url,
                    code = req.code,
                    kind = req.kind,
                    stagingDir = File(req.stagingDir),
                    outBaseName = req.outBaseName,
                    cancel = cancel,
                    onLine = onLine,
                )
            if (cancel()) throw EngineCancelled()
            LegResult.Ok(path)
        } catch (e: EngineCancelled) {
            LegResult.Cancelled
        } catch (e: CancellationException) {
            LegResult.Cancelled
        } catch (t: Throwable) {
            io.saaaveit.app.util.AppLogger.e("SaaaveitEngine", "subtitle download failed for ${req.url}", t)
            ErrorMapper.map(t)
        }

    override fun probeVideo(path: String): VideoProbe? = prober.probe(path)

    override fun version(): String = ENGINE_VERSION

    private data class StreamPair(val video: RawStream, val audio: RawStream?)

    private fun resolveStreams(
        raw: RawStreamInfo,
        parsed: FormatKey.Parsed?,
    ): StreamPair {
        if (parsed == null) {
            val muxed = raw.videoStreams.maxByOrNull { it.height }
            if (muxed != null) return StreamPair(muxed, null)
            val videoOnly =
                raw.videoOnlyStreams.maxByOrNull { it.height }
                    ?: throw BadFormatException("No video stream is served for this video")
            return StreamPair(videoOnly, bestAudio(raw.audioStreams, raw.language))
        }

        if (parsed.audioId == null) {
            val muxed =
                raw.videoStreams.firstOrNull { it.id == parsed.videoId }
                    ?: throw BadFormatException("Stream ${parsed.videoId} is no longer served")
            return StreamPair(muxed, null)
        }

        val video =
            raw.videoOnlyStreams.firstOrNull { it.id == parsed.videoId }
                ?: throw BadFormatException("Video stream ${parsed.videoId} is no longer served")
        val audio =
            originalAudioStream(
                raw.audioStreams.filter { it.id == parsed.audioId },
                raw.language,
            ) ?: throw BadFormatException("Audio stream ${parsed.audioId} is no longer served")
        return StreamPair(video, audio)
    }

    private fun bestAudio(
        streams: List<RawStream>,
        language: String,
    ): RawStream =
        originalAudioStream(streams, language)
            ?: throw BadFormatException("No audio stream is available for a video-only format")

    private fun extOf(stream: RawStream): String {
        if (stream.suffix.isNotEmpty()) return stream.suffix.lowercase()
        val name = stream.formatName
        return when {
            name.contains("webm", true) -> "webm"
            name.contains("mp4", true) || name.contains("mpeg_4", true) -> "mp4"
            else -> "bin"
        }
    }

    private fun warnOnMismatch(
        file: File,
        heightFromExpect: Int?,
        onLine: (String) -> Unit,
    ) {
        if (heightFromExpect == null || heightFromExpect <= 0) return
        val probe = prober.probe(file.absolutePath) ?: return
        if (probe.height > 0 && probe.height != heightFromExpect) {
            onLine("[warn] Codec/height mismatch: expected ${heightFromExpect}p, probed ${probe.height}p")
        }
    }

    private fun heightFromExpect(expectJson: String): Int? {
        if (expectJson.isBlank()) return null
        return try {
            val root = Json.parseToJsonElement(expectJson).jsonObject
            root["height"]?.jsonPrimitive?.intOrNull
                ?: root["format"]?.jsonObject?.get("height")?.jsonPrimitive?.intOrNull
        } catch (_: Throwable) {
            null
        }
    }
}
