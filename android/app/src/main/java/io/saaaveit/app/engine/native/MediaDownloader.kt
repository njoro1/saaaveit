package io.saaaveit.app.engine.native

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

/**
 * OkHttp streaming into the app-private staging directory.
 *
 * No file is published directly: bytes land in `<dest>.part`, and the file is
 * promoted to [dest] only after a complete read. A cancelled or failed
 * single-stream leg keeps the partial file so a retry can resume with an HTTP
 * Range request — the native equivalent of desktop's `--retries` behaviour.
 *
 * Large objects download as parallel Range segments: googlevideo throttles
 * each *connection* to a few tens of KB/s after an initial burst, so a single
 * stream crawls (measured ~17 KiB/s) while 8 parallel ranges sustain
 * multiple MB/s on the same network. Segmented mode is used only when the
 * server honours Range and the object is large enough to amortize it;
 * everything else keeps the resumable single-stream path.
 */
class MediaDownloader(
    // Generous read timeout: throttled googlevideo connections can stall for
    // tens of seconds between chunks; OkHttp's 10s default aborts them.
    private val client: OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build(),
) {
    companion object {
        private const val BUFFER_BYTES = 64 * 1024
        private const val MAX_ATTEMPTS = 4
        private const val MAX_RETRY_DELAY_MS = 8_000L
        private const val MAX_RETRY_AFTER_MS = 30_000L
        private const val MIN_SEGMENTED_BYTES = 512L * 1024L
        private const val MAX_CONNECTIONS = 8
        private const val TARGET_SEGMENTS = 16
        private const val MIN_SEGMENT_BYTES = 256L * 1024L
        private const val PROGRESS_INTERVAL_MS = 250L
        private const val SEGMENT_MAX_ATTEMPTS = 6
        private const val HTTP_FORBIDDEN = 403
        private const val CONNECT_TIMEOUT_SECONDS = 15L
        private const val READ_TIMEOUT_SECONDS = 60L
        private const val WRITE_TIMEOUT_SECONDS = 15L
        private const val TAG = "SaaaveitEngine"

        /** Shared budget: concurrent legs cap total connections through one gate. */
        fun newConnectionGate(): Semaphore = Semaphore(MAX_CONNECTIONS)
    }

    /**
     * Streams [url] to [dest] and returns the total bytes written.
     *
     * [onProgress] receives `(bytesReadIncludingResume, totalBytesOrNull)`;
     * [cancel] is polled regularly and during backoff.
     */
    @Suppress("TooGenericExceptionCaught", "LongParameterList")
    suspend fun download(
        url: String,
        dest: File,
        cancel: () -> Boolean,
        onProgress: (bytesRead: Long, total: Long?) -> Unit,
        onLine: (String) -> Unit = {},
        headers: Map<String, String> = emptyMap(),
        gate: Semaphore? = null,
    ): Long =
        withContext(Dispatchers.IO) {
            dest.parentFile?.mkdirs()
            val part = File(dest.parentFile, "${dest.name}.part")
            onLine("[download] Destination: ${dest.absolutePath}")
            val total = probeTotal(url, headers)
            val written =
                if (total != null && total >= MIN_SEGMENTED_BYTES) {
                    try {
                        downloadSegmented(url, part, total, cancel, onProgress, onLine, headers, gate)
                    } catch (e: EngineCancelled) {
                        throw e
                    } catch (e: Exception) {
                        // The preallocated .part may contain zero-filled holes;
                        // never resume from it single-stream. Restart clean.
                        onLine("[download] Segmented transfer failed (${e.message}); retrying single-stream")
                        part.delete()
                        downloadSingle(url, part, cancel, onProgress, onLine, headers, gate)
                    }
                } else {
                    downloadSingle(url, part, cancel, onProgress, onLine, headers, gate)
                }
            promote(part, dest)
            onLine("[download] Saved $written bytes to ${dest.absolutePath}")
            written
        }

    /** Total object size via a 1-byte Range probe, or null when unsupported. */
    private fun probeTotal(
        url: String,
        headers: Map<String, String>,
    ): Long? {
        val builder = Request.Builder().url(url).header("Range", "bytes=0-0")
        headers.forEach { (name, value) -> builder.addHeader(name, value) }
        return runCatching {
            client.newCall(builder.build()).execute().use { response ->
                if (response.code != 206) {
                    null
                } else {
                    response
                        .header("Content-Range")
                        ?.substringAfterLast('/')
                        ?.toLongOrNull()
                        ?.takeIf { it > 0L }
                }
            }
        }.getOrNull()
    }

    @Suppress("LongParameterList")
    private suspend fun downloadSegmented(
        url: String,
        part: File,
        total: Long,
        cancel: () -> Boolean,
        onProgress: (bytesRead: Long, total: Long?) -> Unit,
        onLine: (String) -> Unit,
        headers: Map<String, String>,
        gate: Semaphore?,
    ): Long = coroutineScope {
        val segmentSize =
            maxOf(MIN_SEGMENT_BYTES, (total + TARGET_SEGMENTS - 1) / TARGET_SEGMENTS)
        val ranges =
            generateSequence(0L) { it + segmentSize }
                .takeWhile { it < total }
                .map { start -> start to min(start + segmentSize, total) - 1 }
                .toList()
        onLine("[download] Segmented download: ${ranges.size} ranges, $MAX_CONNECTIONS connections")
        RandomAccessFile(part, "rw").use { it.setLength(total) }
        val written = AtomicLong(0L)
        val lastNotifiedAt = AtomicLong(0L)
        val effectiveGate = gate ?: Semaphore(MAX_CONNECTIONS)
        ranges
            .map { (start, end) ->
                async {
                    effectiveGate.withPermit {
                        downloadSegment(
                            url, part, start, end, cancel, headers, written, lastNotifiedAt, onProgress, total,
                        )
                    }
                }
            }.awaitAll()
        if (cancel()) throw EngineCancelled()
        if (part.length() != total) {
            throw IOException("Segmented download incomplete: ${part.length()} of $total bytes")
        }
        total
    }

    @Suppress("LongParameterList", "TooGenericExceptionCaught", "ThrowsCount")
    private suspend fun downloadSegment(
        url: String,
        part: File,
        start: Long,
        end: Long,
        cancel: () -> Boolean,
        headers: Map<String, String>,
        written: AtomicLong,
        lastNotifiedAt: AtomicLong,
        onProgress: (bytesRead: Long, total: Long?) -> Unit,
        total: Long,
    ) {
        val expected = end - start + 1
        var segmentDone = 0L
        var attempt = 0
        while (segmentDone < expected) {
            if (cancel()) throw EngineCancelled()
            if (attempt >= SEGMENT_MAX_ATTEMPTS) {
                throw IOException("Segment $start-$end incomplete after $SEGMENT_MAX_ATTEMPTS attempts")
            }
            attempt++
            try {
                downloadSegmentAttempt(
                    url, part, start + segmentDone, end, cancel, headers, written, lastNotifiedAt, onProgress, total,
                ) { read ->
                    segmentDone += read
                }
            } catch (e: EngineCancelled) {
                throw e
            } catch (e: TransferHttpException) {
                throw e
            } catch (e: SegmentRetryException) {
                if (attempt >= SEGMENT_MAX_ATTEMPTS) {
                    throw TransferHttpException(
                        e.httpCode,
                        "Segment HTTP ${e.httpCode} after $SEGMENT_MAX_ATTEMPTS attempts",
                        e,
                    )
                }
                io.saaaveit.app.util.AppLogger.w(TAG, "Segment $start-$end HTTP ${e.httpCode}; retrying", e)
                cancellableDelay(retryDelay(e.retryAfter, attempt), cancel)
            } catch (e: IOException) {
                if (attempt >= SEGMENT_MAX_ATTEMPTS) throw e
                io.saaaveit.app.util.AppLogger.w(TAG, "Segment $start-$end retrying after failure", e)
                cancellableDelay(retryDelay(null, attempt), cancel)
            }
        }
    }

    @Suppress("LongParameterList", "CyclomaticComplexMethod", "NestedBlockDepth", "ThrowsCount")
    private fun downloadSegmentAttempt(
        url: String,
        part: File,
        rangeStart: Long,
        rangeEnd: Long,
        cancel: () -> Boolean,
        headers: Map<String, String>,
        written: AtomicLong,
        lastNotifiedAt: AtomicLong,
        onProgress: (bytesRead: Long, total: Long?) -> Unit,
        total: Long,
        onRead: (Int) -> Unit,
    ) {
        val builder =
            Request
                .Builder()
                .url(url)
                .header("Range", "bytes=$rangeStart-$rangeEnd")
        headers.forEach { (name, value) -> builder.addHeader(name, value) }
        client.newCall(builder.build()).execute().use { response ->
            if (response.code == HTTP_FORBIDDEN || response.code == 429 || response.code in 500..599) {
                throw SegmentRetryException(response.code, response.header("Retry-After"))
            }
            if (response.code != 206) {
                throw TransferHttpException(response.code, "Segment range refused: HTTP ${response.code}")
            }
            val body = response.body ?: throw IOException("Empty segment body")
            RandomAccessFile(part, "rw").use { output ->
                output.seek(rangeStart)
                body.byteStream().use { input ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        if (cancel()) throw EngineCancelled()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        output.write(buffer, 0, read)
                        onRead(read)
                        val now = written.addAndGet(read.toLong())
                        val last = lastNotifiedAt.get()
                        if (now == total || System.currentTimeMillis() - last >= PROGRESS_INTERVAL_MS) {
                            if (lastNotifiedAt.compareAndSet(last, System.currentTimeMillis())) {
                                onProgress(now, total)
                            }
                        }
                    }
                }
            }
        }
    }

    private class SegmentRetryException(
        val httpCode: Int,
        val retryAfter: String?,
    ) : IOException("segment HTTP $httpCode")

    @Suppress("LongMethod", "LongParameterList", "CyclomaticComplexMethod", "NestedBlockDepth", "ThrowsCount")
    private suspend fun downloadSingle(
        url: String,
        part: File,
        cancel: () -> Boolean,
        onProgress: (bytesRead: Long, total: Long?) -> Unit,
        onLine: (String) -> Unit,
        headers: Map<String, String>,
        gate: Semaphore? = null,
    ): Long {
        if (gate != null) {
            return gate.withPermit {
                downloadSingle(url, part, cancel, onProgress, onLine, headers, null)
            }
        }
        var attempt = 0
        while (attempt < MAX_ATTEMPTS) {
            if (cancel()) throw EngineCancelled()

            val resumeFrom = if (part.isFile) part.length() else 0L
            val builder = Request.Builder().url(url)
            headers.forEach { (name, value) -> builder.addHeader(name, value) }
            if (resumeFrom > 0) builder.addHeader("Range", "bytes=$resumeFrom-")

            val response =
                try {
                    client.newCall(builder.build()).execute()
                } catch (e: IOException) {
                    if (cancel()) throw EngineCancelled()
                    attempt++
                    if (attempt >= MAX_ATTEMPTS) throw e
                    onLine("[download] Connection failed (${e.message}); retrying (attempt $attempt)")
                    cancellableDelay(retryDelay(null, attempt), cancel)
                    continue
                }
            try {
                val code = response.code
                if (code == 429 || code in 500..599) {
                    attempt++
                    if (attempt >= MAX_ATTEMPTS) {
                        throw TransferHttpException(code, "HTTP $code after $MAX_ATTEMPTS attempts")
                    }
                    val waitMs = retryDelay(response.header("Retry-After"), attempt)
                    onLine("[download] HTTP $code; retrying in ${waitMs}ms (attempt $attempt)")
                    cancellableDelay(waitMs, cancel)
                    continue
                }
                if (!response.isSuccessful && code != 206) {
                    throw TransferHttpException(code)
                }

                val body = response.body ?: throw IOException("Empty response body")
                val append = code == 206 && resumeFrom > 0
                if (!append && part.isFile && !part.delete()) {
                    throw IOException("Could not reset partial file ${part.name}")
                }
                if (append) onLine("[download] Resuming at byte $resumeFrom")

                val contentLength = response.header("Content-Length")?.toLongOrNull()
                val total = if (contentLength != null) contentLength + resumeFrom else null
                var written = if (append) resumeFrom else 0L

                try {
                    FileOutputStream(part, append).use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(BUFFER_BYTES)
                            while (true) {
                                if (cancel()) throw EngineCancelled()
                                val read = input.read(buffer)
                                if (read < 0) break
                                if (read == 0) continue
                                output.write(buffer, 0, read)
                                written += read
                                onProgress(written, total)
                            }
                        }
                    }
                } catch (e: IOException) {
                    // Connection dropped mid-body (googlevideo does this under
                    // throttling): keep the partial file and resume by Range.
                    if (cancel()) throw EngineCancelled()
                    attempt++
                    if (attempt >= MAX_ATTEMPTS) throw e
                    onLine(
                        "[download] Connection dropped (${e.message}); " +
                            "resuming at ${part.length()} (attempt $attempt)",
                    )
                    cancellableDelay(retryDelay(null, attempt), cancel)
                    continue
                }
                return written
            } finally {
                response.close()
            }
        }
        // Bounded loop always either returns the byte count or throws; this
        // only makes the Long return type explicit to the compiler.
        throw IOException("Download retry budget exhausted")
    }

    private fun retryDelay(
        retryAfter: String?,
        attempt: Int,
    ): Long {
        val seconds = retryAfter?.trim()?.toLongOrNull()
        if (seconds != null && seconds >= 0) {
            return min(seconds * 1_000L, MAX_RETRY_AFTER_MS)
        }
        return min(500L shl (attempt - 1), MAX_RETRY_DELAY_MS)
    }

    private suspend fun cancellableDelay(
        millis: Long,
        cancel: () -> Boolean,
    ) {
        var waited = 0L
        while (waited < millis) {
            if (cancel()) throw EngineCancelled()
            val slice = min(100L, millis - waited)
            delay(slice)
            waited += slice
        }
    }

    private fun promote(
        part: File,
        dest: File,
    ) {
        if (dest.isFile && !dest.delete()) throw IOException("Could not replace ${dest.name}")
        if (part.renameTo(dest)) return
        FileOutputStream(dest).use { output ->
            part.inputStream().use { input -> input.copyTo(output, BUFFER_BYTES) }
        }
        if (!part.delete()) part.deleteOnExit()
    }
}
