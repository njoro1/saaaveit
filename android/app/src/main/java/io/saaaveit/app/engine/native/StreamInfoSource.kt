package io.saaaveit.app.engine.native

/**
 * Source of the raw metadata needed for inspection and for resolving a
 * committed stream key back to a direct URL.
 *
 * [NewPipeStreamInfoSource] implements it against NewPipeExtractor; tests can
 * supply a recorded snapshot. One instance may be reused by [YouTubeEngine]
 * for both `inspect` and the two download legs.
 */
interface StreamInfoSource {
    suspend fun fetch(
        url: String,
        cancel: () -> Boolean,
    ): RawStreamInfo

    fun release() = Unit
}
