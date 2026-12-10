package io.saaaveit.app.engine.native

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractorAdapterTest {
    private fun audio(
        id: String,
        bitrate: Long,
        locale: String,
        type: String,
        trackId: String = locale,
    ) = RawStream(
        id = id,
        url = "https://example.test/audio/$id",
        formatName = "WEBM",
        suffix = "webm",
        bitrate = bitrate,
        audioTrackId = trackId,
        audioLocale = locale,
        audioTrackType = type,
    )

    @Test
    fun `original audio wins over higher-bitrate dub`() {
        val streams =
            listOf(
                audio("251-dub", bitrate = 160_000L, locale = "es", type = "DUBBED"),
                audio("251-orig", bitrate = 128_000L, locale = "en-US", type = "ORIGINAL"),
            )
        assertEquals("251-orig", originalAudioStream(streams, "en")?.id)
        assertEquals("251-orig", originalAudioStream(streams, "")?.id)
    }

    @Test
    fun `locale match wins when no track is tagged original`() {
        val streams =
            listOf(
                audio("a-en", bitrate = 160_000L, locale = "en", type = ""),
                audio("a-es", bitrate = 96_000L, locale = "es", type = ""),
            )
        assertEquals("a-es", originalAudioStream(streams, "es")?.id)
    }

    @Test
    fun `adapter derives language from original audio and merges with it`() {
        val raw =
            RawStreamInfo(
                title = "Dubbed video",
                videoId = "vid1",
                thumbnail = "",
                duration = 60,
                uploader = "Uploader",
                language = "",
                videoOnlyStreams =
                    listOf(
                        RawStream(
                            id = "248",
                            url = "https://example.test/v248",
                            formatName = "VP9",
                            suffix = "webm",
                            height = 720,
                        ),
                    ),
                audioStreams =
                    listOf(
                        audio("251-dub", bitrate = 160_000L, locale = "es", type = "DUBBED"),
                        audio("251-orig", bitrate = 128_000L, locale = "en-US", type = "ORIGINAL"),
                    ),
            )

        val result = ExtractorAdapter().map(raw) { false }

        assertEquals("en", result.language)
        val merged = result.formats.first { it.key.startsWith("v:248+") }
        assertTrue("merged key=${merged.key}", merged.key.endsWith("+a:251-orig"))
    }
}
