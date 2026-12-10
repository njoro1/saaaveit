package io.saaaveit.app.engine

import io.saaaveit.app.domain.model.InspectionResult
import io.saaaveit.app.domain.model.LegResult
import io.saaaveit.app.domain.model.SubtitleRequest
import io.saaaveit.app.domain.model.VideoProbe
import io.saaaveit.app.domain.model.VideoRequest

/**
 * The single frozen engine contract for the Android port (plan §5.1, §11.1).
 *
 * The DTOs are declared in `io.saaaveit.app.domain.model` rather than in this
 * package so that workstreams B (data), E/F (UI) and D (pipeline) can depend on
 * the shapes without importing the engine package at all. They are still part
 * of *this* contract: [InspectionResult], [VideoRequest], [SubtitleRequest],
 * [VideoProbe] and [LegResult] may only change via a Wave-0 contract patch.
 *
 * Implementations (`YouTubeEngine`, `FixtureMediaEngine`) live in
 * the `engine/native` package and are owned by workstream A. Nothing outside the engine
 * layer may import an implementation class.
 *
 * Behavioural rules carried over from the desktop engine and its fixtures:
 *  - `inspect` performs a generation/cancel check before publishing; a stale
 *    result must be dropped by the caller, never returned as an error.
 *  - `downloadVideo` and `downloadSubtitle` are independent legs. A failed
 *    video leg must never suppress the subtitle leg, and vice versa.
 *  - `onLine` carries raw engine lines (used for stage inference and `[warn]`
 *    notices); `onPercent` carries 0..100 for the video leg only.
 *  - `cancel` is polled frequently (every read/chunk) and must make the leg
 *    return [LegResult.Cancelled] rather than an error.
 *  - `probeVideo` is a synchronous, best-effort post-download check; `null`
 *    means "could not probe", not "bad file".
 */
interface MediaEngine {
    suspend fun inspect(
        url: String,
        cancel: () -> Boolean,
    ): InspectionResult

    suspend fun downloadVideo(
        req: VideoRequest,
        onLine: (String) -> Unit,
        onPercent: (Int) -> Unit,
        cancel: () -> Boolean,
    ): LegResult

    suspend fun downloadSubtitle(
        req: SubtitleRequest,
        onLine: (String) -> Unit,
        cancel: () -> Boolean,
    ): LegResult

    fun probeVideo(path: String): VideoProbe?

    fun version(): String
}
