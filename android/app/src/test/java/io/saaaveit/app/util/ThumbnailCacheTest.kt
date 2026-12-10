package io.saaaveit.app.util

import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ThumbnailCacheTest {
    private class Fetcher(
        var response: ThumbnailResponse? = ThumbnailResponse(null, "image".toByteArray()),
        var throwError: Boolean = false,
    ) : ThumbnailFetcher {
        val urls = mutableListOf<String>()

        override fun fetch(url: String): ThumbnailResponse? {
            urls += url
            if (throwError) throw RuntimeException("connection reset")
            return response
        }
    }

    private class Processor(
        var dimensions: Pair<Int, Int>? = 64 to 36,
        var png: ByteArray? = "png-bytes".toByteArray(),
    ) : ThumbnailImageProcessor {
        var prepareCalls = 0

        override fun dimensions(bytes: ByteArray): Pair<Int, Int>? = dimensions

        override fun prepare(bytes: ByteArray, maxWidth: Int, radiusRatio: Float): ByteArray? {
            prepareCalls++
            return png
        }
    }

    private fun cache(
        fetcher: Fetcher = Fetcher(),
        processor: Processor = Processor(),
    ): Pair<ThumbnailCache, File> {
        val root = Files.createTempDirectory("saaaveit-thumbs").toFile()
        return ThumbnailCache(root, fetcher, processor, UnconfinedTestDispatcher()) to root
    }

    private val remote = "https://img.example/thumb.jpg"

    @Test
    fun a_web_url_is_cached_under_a_local_file_url() = runTest {
        val fetcher = Fetcher()
        val processor = Processor()
        val (cache, root) = cache(fetcher, processor)

        val url = cache.cacheThumbnail("abc123", remote)

        assertEquals(listOf(remote), fetcher.urls)
        assertEquals(1, processor.prepareCalls)
        val target = File(ThumbnailCache.thumbnailDir(root), "abc123.png")
        assertEquals(ThumbnailCache.fileUrl(target), url)
        assertTrue(url.startsWith("file://"))
        assertEquals("png-bytes", String(target.readBytes()))
    }

    @Test
    fun only_http_and_https_urls_are_fetched() = runTest {
        for (url in listOf(
            "file:///C:/Users/victim/notes.txt",
            "ftp://img.example/thumb.jpg",
            "C:/Users/victim/notes.txt",
            "not a url",
        )) {
            val fetcher = Fetcher()
            val (cache, root) = cache(fetcher)
            assertEquals("", cache.cacheThumbnail("abc123", url))
            assertTrue(fetcher.urls.isEmpty())
            assertTrue(ThumbnailCache.thumbnailDir(root).listFiles().isNullOrEmpty())
        }
    }

    @Test
    fun a_declared_oversized_thumbnail_is_rejected_without_decoding() = runTest {
        val fetcher = Fetcher(
            ThumbnailResponse(ThumbnailCache.MAX_BYTES + 1L, "tiny".toByteArray()),
        )
        val processor = Processor()
        val (cache, root) = cache(fetcher, processor)

        assertEquals("", cache.cacheThumbnail("abc123", remote))
        assertEquals(0, processor.prepareCalls)
        assertTrue(ThumbnailCache.thumbnailDir(root).listFiles().isNullOrEmpty())
    }

    @Test
    fun an_oversized_body_is_rejected_even_without_a_content_length() = runTest {
        val fetcher = Fetcher(ThumbnailResponse(null, ByteArray(ThumbnailCache.MAX_BYTES + 1)))
        val (cache, root) = cache(fetcher)

        assertEquals("", cache.cacheThumbnail("abc123", remote))
        assertTrue(ThumbnailCache.thumbnailDir(root).listFiles().isNullOrEmpty())
    }

    @Test
    fun an_absurd_decoded_pixel_count_is_rejected() = runTest {
        val processor = Processor(dimensions = 640 to 200_000)
        val (cache, root) = cache(processor = processor)

        assertEquals("", cache.cacheThumbnail("abc123", remote))
        assertEquals(0, processor.prepareCalls)
        assertTrue(ThumbnailCache.thumbnailDir(root).listFiles().isNullOrEmpty())
    }

    @Test
    fun undecodable_and_failed_fetches_are_silent() = runTest {
        val undecodable = cache(processor = Processor(dimensions = null))
        assertEquals("", undecodable.first.cacheThumbnail("abc123", remote))

        val offline = cache(fetcher = Fetcher(throwError = true))
        assertEquals("", offline.first.cacheThumbnail("abc123", remote))
    }

    @Test
    fun a_cache_hit_never_touches_the_network() = runTest {
        val fetcher = Fetcher()
        val (cache, root) = cache(fetcher)
        val target = File(ThumbnailCache.thumbnailDir(root).also { it.mkdirs() }, "abc123.png")
        target.writeBytes("cached".toByteArray())

        assertEquals(ThumbnailCache.fileUrl(target), cache.cacheThumbnail("abc123", remote))
        assertTrue(fetcher.urls.isEmpty())
        assertEquals(ThumbnailCache.fileUrl(target), cache.cachedThumbnail("abc123"))
    }

    @Test
    fun the_video_id_is_sanitised_and_an_empty_id_is_refused() = runTest {
        assertEquals("______evil_id", ThumbnailCache.safeId("../../evil/id"))
        val fetcher = Fetcher()
        val (cache, root) = cache(fetcher)
        assertEquals("", cache.cacheThumbnail("   ", remote))
        assertEquals("", cache.cachedThumbnail("   "))
        assertTrue(fetcher.urls.isEmpty())

        cache.cacheThumbnail("../../evil/id", remote)
        val files = ThumbnailCache.thumbnailDir(root).listFiles()?.map { it.name }
        assertEquals(listOf("______evil_id.png"), files)
    }

    @Test
    fun centre_crop_uses_sixteen_by_nine_and_trims_the_long_axis() {
        assertEquals(CropRect(0, 0, 64, 36), centerCropRect(64, 36))
        assertEquals(CropRect(0, 4, 40, 22), centerCropRect(40, 30)) // 4:3 letterbox
        assertEquals(CropRect(53, 0, 533, 300), centerCropRect(640, 300))
        assertEquals(CropRect(0, 0, 0, 0), centerCropRect(0, 0))
    }
}
