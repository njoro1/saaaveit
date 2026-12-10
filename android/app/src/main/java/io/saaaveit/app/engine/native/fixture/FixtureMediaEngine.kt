package io.saaaveit.app.engine.native.fixture

import io.saaaveit.app.domain.model.InspectionResult
import io.saaaveit.app.domain.model.LegResult
import io.saaaveit.app.domain.model.SubtitleRequest
import io.saaaveit.app.domain.model.VideoProbe
import io.saaaveit.app.domain.model.VideoRequest
import io.saaaveit.app.engine.MediaEngine
import io.saaaveit.app.engine.native.ENGINE_VERSION
import java.io.File

/**
 * Fixture-backed [MediaEngine] shipped by workstream A (plan §11.4).
 *
 * It satisfies the same contract as [io.saaaveit.app.engine.native.YouTubeEngine]
 * without a live URL, a network call or a device. UI, data and worker suites
 * test against this implementation so the real engine can be swapped in for
 * the W4 gate only.
 */
class FixtureMediaEngine(
    private val fixturesRoot: File = FixtureJson.root(),
) : MediaEngine {
    override suspend fun inspect(
        url: String,
        cancel: () -> Boolean,
    ): InspectionResult {
        if (cancel()) throw IllegalStateException("inspection cancelled")
        return inspectFixture(fixtureNameFor(url))
    }

    /** Explicit fixture access for contract tests. */
    fun inspectFixture(name: String): InspectionResult = FixtureJson.inspection(name, fixturesRoot)

    override suspend fun downloadVideo(
        req: VideoRequest,
        onLine: (String) -> Unit,
        onPercent: (Int) -> Unit,
        cancel: () -> Boolean,
    ): LegResult {
        if (cancel()) return LegResult.Cancelled
        val staging = File(req.stagingDir)
        staging.mkdirs()
        val output = File(staging, "${req.outBaseName}.mp4")
        output.createNewFile()
        onLine("[download] Fixture video: ${req.formatKey}")
        onLine("[download] Saved to: ${output.absolutePath}")
        onPercent(100)
        return LegResult.Ok(output.absolutePath)
    }

    override suspend fun downloadSubtitle(
        req: SubtitleRequest,
        onLine: (String) -> Unit,
        cancel: () -> Boolean,
    ): LegResult {
        if (cancel()) return LegResult.Cancelled
        val staging = File(req.stagingDir)
        staging.mkdirs()
        val suffix = if (req.kind.wireValue == "auto") "${req.code}.auto" else req.code
        val output = File(staging, "${req.outBaseName}.$suffix.srt")
        output.createNewFile()
        onLine("[subtitle] Writing subtitles to: ${output.absolutePath}")
        return LegResult.Ok(output.absolutePath)
    }

    override fun probeVideo(path: String): VideoProbe? = null

    override fun version(): String = ENGINE_VERSION

    private fun fixtureNameFor(url: String): String =
        when {
            url.contains("auto", true) -> "inspection_auto_only.json"
            url.contains("video_only", true) || url.contains("video-only", true) ->
                "inspection_video_only.json"
            else -> "inspection_standard.json"
        }
}
