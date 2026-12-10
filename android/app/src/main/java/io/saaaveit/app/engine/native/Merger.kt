package io.saaaveit.app.engine.native

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * ffmpeg `-c copy` mux for `mergeRequired` rows only.
 *
 * The bundled LGPL ffmpeg **directory is passed in explicitly** by workstream D
 * (plan §5.3 / Gate D); the engine never downloads or locates a binary on its
 * own. stderr is parsed for progress, and cancellation destroys the process.
 */
class Merger {
    companion object {
        private val TIME_RE = Regex("time=(\\d+):(\\d+):(\\d+(?:\\.\\d+)?)")
    }

    suspend fun merge(
        video: File,
        audio: File,
        output: File,
        ffmpegDir: String,
        cancel: () -> Boolean,
        onLine: (String) -> Unit,
    ): File =
        withContext(Dispatchers.IO) {
            if (ffmpegDir.isBlank()) throw MuxException("Bundled ffmpeg directory is not configured")
            val binaryName =
                if (System.getProperty("os.name").contains("win", true)) {
                    "ffmpeg.exe"
                } else {
                    "ffmpeg"
                }
            val binary = File(ffmpegDir, binaryName)
            if (!binary.isFile) throw MuxException("ffmpeg binary missing at ${binary.absolutePath}")

            output.parentFile?.mkdirs()
            val command =
                listOf(
                    binary.absolutePath,
                    "-y",
                    "-hide_banner",
                    "-i", video.absolutePath,
                    "-i", audio.absolutePath,
                    "-c", "copy",
                    "-movflags", "+faststart",
                    output.absolutePath,
                )
            onLine("[ffmpeg] Muxing video and audio (ffmpeg -c copy, +faststart) ...")

            val process =
                ProcessBuilder(command)
                    .directory(File(ffmpegDir))
                    .redirectErrorStream(true)
                    .start()
            val tail = ArrayDeque<String>()
            try {
                process.outputStream.close()
                process.inputStream.bufferedReader().use { reader ->
                    while (true) {
                        if (cancel()) {
                            destroy(process)
                            throw EngineCancelled()
                        }
                        val line = reader.readLine() ?: break
                        if (tail.size >= 12) tail.removeFirst()
                        tail.addLast(line)
                        val progress = TIME_RE.find(line)
                        if (progress != null) {
                            onLine(
                                "[ffmpeg] Merging at ${progress.groupValues[1]}:" +
                                    "${progress.groupValues[2]}:${progress.groupValues[3]}",
                            )
                        } else if (line.isNotBlank()) {
                            onLine("[ffmpeg] $line")
                        }
                    }
                }
                val exit = process.waitFor()
                if (exit != 0) {
                    throw MuxException("ffmpeg exited with code $exit: ${tail.lastOrNull().orEmpty()}")
                }
                if (!output.isFile) throw MuxException("ffmpeg produced no output file")
                onLine("[ffmpeg] Muxed output: ${output.absolutePath}")
                output
            } finally {
                if (process.isAlive) destroy(process)
            }
        }

    private fun destroy(process: Process) {
        process.destroy()
        if (!process.waitFor(1, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            process.waitFor(1, TimeUnit.SECONDS)
        }
    }
}
