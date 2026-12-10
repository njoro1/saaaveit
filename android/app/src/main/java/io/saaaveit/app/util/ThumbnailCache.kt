package io.saaaveit.app.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URI
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * The centre-crop rectangle used by desktop `thumbnail._prepare`.
 *
 * Kept as a pure function so the geometry can be asserted in a JVM test
 * without a bitmap or an emulator: 40x30 -> 40x22, 1280x720 -> unchanged.
 */
data class CropRect(val left: Int, val top: Int, val width: Int, val height: Int)

fun centerCropRect(
    width: Int,
    height: Int,
): CropRect {
    if (width <= 0 || height <= 0) return CropRect(0, 0, 0, 0)
    if (width * 9 > height * 16) {
        val cropWidth = maxOf(1, height * 16 / 9)
        return CropRect((width - cropWidth) / 2, 0, cropWidth, height)
    }
    if (width * 9 < height * 16) {
        val cropHeight = maxOf(1, width * 9 / 16)
        return CropRect(0, (height - cropHeight) / 2, width, cropHeight)
    }
    return CropRect(0, 0, width, height)
}

/** A bounded download response: declared length plus at most [MAX_BYTES]+1 bytes. */
data class ThumbnailResponse(val contentLength: Long?, val body: ByteArray)

/** Injectable so tests never touch a socket. */
fun interface ThumbnailFetcher {
    fun fetch(url: String): ThumbnailResponse?
}

class OkHttpThumbnailFetcher
    @Inject
    constructor() : ThumbnailFetcher {
        private val client =
            OkHttpClient.Builder()
                .connectTimeout(TIMEOUT_SECONDS.toLong(), TimeUnit.SECONDS)
                .readTimeout(TIMEOUT_SECONDS.toLong(), TimeUnit.SECONDS)
                .build()

        @Suppress("TooGenericExceptionCaught")
        override fun fetch(url: String): ThumbnailResponse? =
            try {
                val request = Request.Builder().url(url).build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return null
                    val declared = response.header("Content-Length")?.toLongOrNull()
                    val stream = response.body?.byteStream() ?: return null
                    val body = readCapped(stream, ThumbnailCache.MAX_BYTES + 1) ?: return null
                    ThumbnailResponse(declared, body)
                }
            } catch (error: Exception) {
                // A thumbnail is decorative; inspection must never fail because of it.
                null
            }

        private fun readCapped(
            input: InputStream,
            limit: Int,
        ): ByteArray? {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > limit) return null
                output.write(buffer, 0, read)
            }
            return output.toByteArray()
        }

        companion object {
            private const val TIMEOUT_SECONDS = 6
        }
    }

/**
 * Decode/downscale/crop/round/encode, isolated so the byte and pixel caps can
 * be tested without Android graphics classes.
 */
interface ThumbnailImageProcessor {
    /** `null` means the bytes do not decode as an image. */
    fun dimensions(bytes: ByteArray): Pair<Int, Int>?

    /** PNG bytes of the downscaled, centre-cropped, rounded image. */
    fun prepare(
        bytes: ByteArray,
        maxWidth: Int,
        radiusRatio: Float,
    ): ByteArray?
}

class AndroidThumbnailImageProcessor
    @Inject
    constructor() : ThumbnailImageProcessor {
        override fun dimensions(bytes: ByteArray): Pair<Int, Int>? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            return bounds.outWidth to bounds.outHeight
        }

        override fun prepare(
            bytes: ByteArray,
            maxWidth: Int,
            radiusRatio: Float,
        ): ByteArray? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample / 2 >= maxWidth && bounds.outHeight / sample / 2 >= 1) {
                sample *= 2
            }
            val decoded =
                BitmapFactory.decodeByteArray(
                    bytes,
                    0,
                    bytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                ) ?: return null

            var image = decoded
            if (image.width > maxWidth) {
                val scaled =
                    Bitmap.createScaledBitmap(
                        image,
                        maxWidth,
                        maxOf(1, image.height * maxWidth / image.width),
                        true,
                    )
                if (scaled !== image) image.recycle()
                image = scaled
            }
            val crop = centerCropRect(image.width, image.height)
            if (crop.width != image.width || crop.height != image.height) {
                val cropped = Bitmap.createBitmap(image, crop.left, crop.top, crop.width, crop.height)
                image.recycle()
                image = cropped
            }

            val rounded = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(rounded)
            canvas.drawColor(Color.TRANSPARENT)
            val radius = maxOf(2f, image.width * radiusRatio)
            val path =
                Path().apply {
                    addRoundRect(
                        RectF(0f, 0f, image.width.toFloat(), image.height.toFloat()),
                        radius,
                        radius,
                        Path.Direction.CW,
                    )
                }
            canvas.save()
            canvas.clipPath(path)
            canvas.drawBitmap(image, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG))
            canvas.restore()

            val encoded = ByteArrayOutputStream()
            if (!rounded.compress(Bitmap.CompressFormat.PNG, 100, encoded)) return null
            image.recycle()
            rounded.recycle()
            return encoded.toByteArray()
        }
    }

/**
 * Local thumbnail cache, ported rule-for-rule from `app/thumbnail.py`.
 *
 * No remote URL is ever handed to Compose: inspection calls [cacheThumbnail]
 * and the UI renders the returned `file://` URL. All failures return `""`.
 */
class ThumbnailCache(
    private val root: File,
    private val fetcher: ThumbnailFetcher,
    private val processor: ThumbnailImageProcessor,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /** An already cached local URL, or `""`. Never touches the network. */
    fun cachedThumbnail(videoId: String): String {
        val safe = safeId(videoId)
        if (safe.isEmpty()) return ""
        val target = File(thumbnailDir(root), "$safe.png")
        return if (target.isFile && target.length() > 0) fileUrl(target) else ""
    }

    /** Fetch, cap, crop and cache; returns a local `file://` URL or `""`. */
    @Suppress("TooGenericExceptionCaught")
    suspend fun cacheThumbnail(
        videoId: String,
        remoteUrl: String,
    ): String =
        withContext(io) {
            try {
                val safe = safeId(videoId)
                if (safe.isEmpty()) return@withContext ""
                val directory = thumbnailDir(root)
                val target = File(directory, "$safe.png")
                cachedThumbnail(videoId).takeIf { it.isNotBlank() }?.let { return@withContext it }
                if (remoteUrl.isBlank() || !isWebUrl(remoteUrl)) return@withContext ""

                val response = fetcher.fetch(remoteUrl) ?: return@withContext ""
                val declared = response.contentLength
                if (declared != null && declared > MAX_BYTES) return@withContext ""
                val body = response.body
                if (body.isEmpty() || body.size > MAX_BYTES) return@withContext ""

                val dimensions = processor.dimensions(body) ?: return@withContext ""
                if (dimensions.first.toLong() * dimensions.second.toLong() > MAX_PIXELS) {
                    return@withContext ""
                }
                val png =
                    processor.prepare(body, MAX_WIDTH, RADIUS_RATIO)
                        ?: return@withContext ""
                if (png.isEmpty()) return@withContext ""

                directory.mkdirs()
                val temporary = File(directory, "$safe.part")
                try {
                    temporary.writeBytes(png)
                    if (!temporary.renameTo(target)) return@withContext ""
                } finally {
                    if (temporary.exists()) temporary.delete()
                }
                fileUrl(target)
            } catch (error: Exception) {
                ""
            }
        }

    companion object {
        const val MAX_BYTES: Int = 5 * 1024 * 1024
        const val MAX_WIDTH: Int = 640
        const val MAX_PIXELS: Int = 40_000_000
        const val RADIUS_RATIO: Float = 0.045f

        private val SAFE_ID = Regex("[^A-Za-z0-9_-]")
        private val WEB_SCHEMES = setOf("http", "https")

        fun thumbnailDir(root: File): File = File(root, "thumbs")

        fun safeId(videoId: String): String = SAFE_ID.replace(videoId.trim(), "_")

        /** Same shape as desktop's `QUrl.fromLocalFile(...).toString()`. */
        fun fileUrl(file: File): String = "file://${file.absolutePath}"

        private fun isWebUrl(url: String): Boolean =
            try {
                URI.create(url).scheme?.lowercase() in WEB_SCHEMES
            } catch (error: Exception) {
                false
            }
    }
}
