package io.saaaveit.app.engine.native

import io.saaaveit.app.domain.model.SubtitleKind
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Fetches one subtitle track and saves it with desktop filename parity.
 *
 * WebVTT is converted to SRT so the saved file keeps the `.srt` shape. When
 * conversion is not possible the raw payload is written with its **real**
 * extension (`.vtt`, `.srv3`, …) and a `[warn]` line is emitted so the worker
 * can surface the notice instead of silently claiming an SRT was saved.
 */
class SubtitleFetcher(
    private val downloader: MediaDownloader = MediaDownloader(),
) {
    companion object {
        private val TIMESTAMP =
            Regex(
                "^\\s*(?:(\\d{2}):)?(\\d{1,2}):(\\d{2})[.,](\\d{3})\\s*-->\\s*" +
                    "(?:(\\d{2}):)?(\\d{1,2}):(\\d{2})[.,](\\d{3})(?:\\s+.*)?$",
            )
        private val SKIP_BLOCK = Regex("^(NOTE|STYLE|REGION)\\b", RegexOption.IGNORE_CASE)

        /**
         * Pure VTT → SRT conversion, exposed for the authored contract tests.
         * Returns `null` when the payload is not WebVTT-with-cues.
         */
        fun convertVttToSrt(vtt: String): String? {
            val text = vtt.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
            val lines = text.lines()
            val out = StringBuilder()
            var counter = 0
            var index = 0
            var inCue = false
            var cueLines = mutableListOf<String>()

            fun flushCue() {
                if (!inCue) return
                if (cueLines.isNotEmpty()) {
                    if (counter > 0) out.append('\n')
                    counter++
                    out.append(counter).append('\n')
                    out.append(cueLines.joinToString("\n")).append('\n')
                }
                cueLines = mutableListOf()
                inCue = false
            }

            while (index < lines.size) {
                val line = lines[index]
                val match = TIMESTAMP.matchEntire(line)
                if (match != null) {
                    flushCue()
                    val start = formatTime(match.groupValues[1], match.groupValues[2], match.groupValues[3], match.groupValues[4])
                    val end = formatTime(match.groupValues[5], match.groupValues[6], match.groupValues[7], match.groupValues[8])
                    inCue = true
                    cueLines.add("$start --> $end")
                    index++
                    continue
                }
                if (inCue) {
                    if (line.isBlank()) {
                        flushCue()
                    } else {
                        cueLines.add(line.trimEnd())
                    }
                } else if (SKIP_BLOCK.containsMatchIn(line.trim())) {
                    while (index < lines.size && lines[index].isNotBlank()) index++
                }
                index++
            }
            flushCue()
            return if (counter == 0) null else out.toString()
        }

        private fun formatTime(
            hour: String?,
            minute: String,
            second: String,
            millis: String,
        ): String {
            val h = (hour?.takeIf { it.isNotEmpty() } ?: "00").padStart(2, '0')
            return "$h:$minute:$second,$millis"
        }

        /** Real extension of the served payload, used only on conversion fallback. */
        fun extensionOf(url: String): String {
            val path = url.substringBefore('?').substringBefore('#')
            val name = path.substringAfterLast('/')
            val ext = name.substringAfterLast('.', "")
            return if (ext.isNotEmpty() && ext.all { it.isLetterOrDigit() }) {
                ext.lowercase()
            } else {
                "vtt"
            }
        }
    }

    suspend fun fetch(
        url: String,
        code: String,
        kind: SubtitleKind,
        stagingDir: File,
        outBaseName: String,
        cancel: () -> Boolean,
        onLine: (String) -> Unit,
    ): String {
        stagingDir.mkdirs()
        if (cancel()) throw EngineCancelled()

        val raw = File(stagingDir, "$outBaseName.$code.${kind.wireValue}.raw")
        downloader.download(
            url = url,
            dest = raw,
            cancel = cancel,
            onProgress = { _, _ -> Unit },
            onLine = onLine,
        )
        if (cancel()) throw EngineCancelled()

        val payload = String(raw.readBytes(), StandardCharsets.UTF_8)
        val converted = convertVttToSrt(payload)
        val suffix = if (kind == SubtitleKind.AUTO) "$code.auto" else code
        val final =
            if (converted != null) {
                File(stagingDir, "$outBaseName.$suffix.srt")
            } else {
                val ext = extensionOf(url)
                onLine("[warn] VTT→SRT conversion failed; saved .$ext")
                File(stagingDir, "$outBaseName.$suffix.$ext")
            }

        final.writeBytes(
            (converted ?: payload).toByteArray(StandardCharsets.UTF_8),
        )
        if (!raw.delete()) raw.deleteOnExit()
        val line = "[subtitle] Writing subtitles to: ${final.absolutePath}"
        onLine(line)
        return final.absolutePath
    }
}
