package io.saaaveit.app.engine.native

/**
 * The stable, opaque stream selector persisted as `formatSelector`.
 *
 * Grammar (frozen by `FormatOption.key` in `domain/model/Models.kt`):
 *  - `best` — synthesised "Best available" row;
 *  - `v:<id>` — one muxed stream;
 *  - `v:<videoId>+a:<audioId>` — video-only stream plus a separate audio mux.
 *
 * Retry replays the key verbatim; nothing ever parses a label to pick streams.
 */
object FormatKey {
    const val BEST: String = "best"

    private val KEY_RE = Regex("^v:([A-Za-z0-9_.-]+)(?:\\+a:([A-Za-z0-9_.-]+))?$")

    data class Parsed(val videoId: String, val audioId: String?)

    fun parse(key: String): Parsed? {
        if (key == BEST) return null
        val match = KEY_RE.matchEntire(key) ?: return null
        return Parsed(
            videoId = match.groupValues[1],
            audioId = match.groupValues[2].ifEmpty { null },
        )
    }

    fun muxed(videoId: String): String = "v:$videoId"

    fun merged(
        videoId: String,
        audioId: String,
    ): String = "v:$videoId+a:$audioId"
}
