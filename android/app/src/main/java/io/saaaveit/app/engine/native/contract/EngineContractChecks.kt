@file:Suppress("MaxLineLength")

package io.saaaveit.app.engine.native.contract

import io.saaaveit.app.domain.model.FailureCode
import io.saaaveit.app.domain.model.FormatOption
import io.saaaveit.app.domain.model.SubtitleKind
import io.saaaveit.app.engine.native.ENGINE_VERSION
import io.saaaveit.app.engine.native.ErrorMapper
import io.saaaveit.app.engine.native.FormatKey
import io.saaaveit.app.engine.native.SubtitleFetcher
import io.saaaveit.app.engine.native.fixture.FixtureJson
import io.saaaveit.app.engine.native.fixture.FixtureMediaEngine
import java.io.File
import java.util.Locale

/**
 * Engine contract checks — **authored, never executed during W0–W3**.
 *
 * These are plain Kotlin checks (no JUnit dependency) so they live beside the
 * engine code without breaking the frozen build file, where JUnit is only a
 * `testImplementation`. Workstream H wraps `runAll()` in a JUnit test at W4.
 * Every assertion reads the read-only `fixtures/` oracle; no test uses a live
 * URL, a device or a real network call.
 */
object EngineContractChecks {
    private const val STANDARD = "inspection_standard.json"
    private const val AUTO_ONLY = "inspection_auto_only.json"
    private const val VIDEO_ONLY = "inspection_video_only.json"
    private val INSPECTIONS = listOf(STANDARD, AUTO_ONLY, VIDEO_ONLY)

    fun runAll(root: File = FixtureJson.root()) {
        checkInspectionFixtures(root)
        checkFailureFixtures(root)
        checkVttConversion()
        checkFormatKeys()
        checkHttpClassification()
        checkFixtureEngineInterchangeability(root)
    }

    fun checkInspectionFixtures(root: File = FixtureJson.root()) {
        INSPECTIONS.forEach { name -> checkInspection(FixtureJson.inspection(name, root), name) }
    }

    private fun checkInspection(
        result: io.saaaveit.app.domain.model.InspectionResult,
        name: String,
    ) {
        check(result.title.isNotBlank()) { "$name: empty title" }
        check(result.videoId.isNotBlank()) { "$name: empty videoId" }
        check(result.thumbnail.startsWith("https://")) { "$name: thumbnail is not a recorded https URL" }
        check(result.duration >= 0) { "$name: negative duration" }

        val best = result.formats.firstOrNull() ?: error("$name: no Best row")
        check(best.key == FormatKey.BEST) { "$name: Best row must be first" }
        check(best.codec == "best") { "$name: Best row codec must be 'best'" }
        check(best.height == 0 && best.fps == null && best.sizeBytes == null) {
            "$name: Best row sentinels must be height=0, fps=null, sizeBytes=null"
        }
        check(!best.mergeRequired) { "$name: Best row must not require a merge" }
        check(best.label == "Best available (any codec)") { "$name: Best label drift" }

        val rows = result.formats.drop(1)
        check(rows.map { it.key }.toSet().size == rows.size) { "$name: duplicate format keys" }
        check(result.formats.map { it.key }.toSet().size == result.formats.size) {
            "$name: duplicate format keys including Best"
        }
        rows.forEach { row -> checkFormatRow(row, name) }

        check(result.codecs == listOf("av1", "vp9", "h264").filter { it in result.codecs }) {
            "$name: codecs must be a preference-ordered subset of av1/vp9/h264"
        }
        check(result.resolutions.isNotEmpty() && result.resolutions.all { it > 0 }) {
            "$name: resolutions must be positive heights in this fixture shape"
        }
        check(result.resolutions == result.resolutions.sortedDescending().distinct()) {
            "$name: resolutions must be descending and unique"
        }

        checkSubtitleTracks(result, name)
    }

    private fun checkFormatRow(
        row: FormatOption,
        name: String,
    ) {
        val parsed = FormatKey.parse(row.key)
        check(parsed != null) { "$name: bad key grammar '${row.key}'" }
        if (parsed == null) return
        if (row.mergeRequired) {
            check(parsed.audioId != null && row.key.contains("+a:")) {
                "$name: merge row must carry an audio id in its key"
            }
            check(row.label.contains("video + audio merge")) {
                "$name: merge row label must state the mux"
            }
        } else {
            check(parsed.audioId == null) { "$name: muxed row must not carry an audio id" }
            check(!row.label.contains("video + audio merge")) {
                "$name: muxed row must not mention a merge"
            }
        }
        check(row.height > 0) { "$name: non-best row has no height" }
        check(row.ext.isNotEmpty()) { "$name: non-best row has no container" }
        check(row.label.contains("${row.height}p")) { "$name: label/height mismatch" }
    }

    private fun checkSubtitleTracks(
        result: io.saaaveit.app.domain.model.InspectionResult,
        name: String,
    ) {
        val tracks = result.subtitleTracks
        check(tracks.none { it.code.contains("live", true) || it.name.contains("live chat", true) }) {
            "$name: live_chat must never be a track"
        }
        check(tracks.map { it.selectionId }.toSet().size == tracks.size) {
            "$name: code|kind must uniquely identify a track"
        }
        val manual = tracks.filter { it.kind == SubtitleKind.MANUAL }
        val auto = tracks.filter { it.kind == SubtitleKind.AUTO }
        check(tracks == manual + auto) { "$name: manual tracks must precede auto tracks" }
        check(
            manual.map { it.code.lowercase(Locale.ROOT) } ==
                manual.map { it.code.lowercase(Locale.ROOT) }.sorted(),
        ) {
            "$name: manual tracks must be sorted by code"
        }
        check(
            auto.map { it.code.lowercase(Locale.ROOT) } ==
                auto.map { it.code.lowercase(Locale.ROOT) }.sorted(),
        ) {
            "$name: auto tracks must be sorted by code"
        }
        tracks.forEach { track ->
            check(track.label == "${track.name} · ${track.kind.wireValue}") {
                "$name: label must be name + kind"
            }
            val expectedOriginal =
                result.language
                    .substringBefore("-").equals(track.code.substringBefore("-"), true) &&
                    result.language.isNotBlank()
            check(track.isOriginal == expectedOriginal) {
                "$name: isOriginal must use base-language matching"
            }
        }
        if (name == VIDEO_ONLY || result.language.isEmpty()) {
            check(result.defaultSubtitleTrack == null) { "$name: default must be null" }
        } else {
            val default = result.defaultSubtitleTrack ?: error("$name: expected a default track")
            check(
                default.isOriginal ||
                    default.code.equals(result.language, true) ||
                    default.code.equals(result.language.substringBefore("-"), true),
            ) {
                "$name: default must follow the original language"
            }
        }
        if (name == STANDARD) {
            check(tracks.count { it.code == "en" } == 2) {
                "$name: duplicate en codes (manual + auto) must survive"
            }
            check(tracks.first { it.code == "ja" }.kind == SubtitleKind.MANUAL) {
                "$name: manual ja must win over auto ja"
            }
        }
    }

    fun checkFailureFixtures(root: File = FixtureJson.root()) {
        val failures = FixtureJson.failures(root)
        check(failures.size == 4) { "expected four recorded failure fixtures" }
        failures.forEach { expected ->
            check(ErrorMapper.classifyLine(expected.sourceLine) == expected.code) {
                "classification drift for '${expected.sourceLine}': got " +
                    "${ErrorMapper.classifyLine(expected.sourceLine)}, expected ${expected.code}"
            }
            val actual = ErrorMapper.failureFor(expected.code, expected.sourceLine)
            check(actual.title == expected.title) { "${expected.code}: title drift" }
            check(actual.detail == expected.detail) { "${expected.code}: detail drift" }
            check(actual.remediation == expected.remediation) {
                "${expected.code}: remediation drift"
            }
            check(ErrorMapper.map(Throwable(expected.sourceLine)).code == expected.code) {
                "${expected.code}: throwable mapping drift"
            }
        }
        val codes = failures.map { it.code }.toSet()
        listOf(
            FailureCode.throttled,
            FailureCode.restricted,
            FailureCode.unavailable,
            FailureCode.network,
        ).forEach { check(it in codes) { "missing failure fixture for $it" } }
    }

    fun checkVttConversion() {
        val vtt =
            """
            WEBVTT

            NOTE a comment
            continued here

            1
            00:00:01.000 --> 00:00:03.500 align:start
            Hello <b>world</b>
            second line

            00:04.000 --> 00:06.000
            Later cue
            """.trimIndent()
        val expected =
            """
            1
            00:00:01,000 --> 00:00:03,500
            Hello <b>world</b>
            second line

            2
            00:00:04,000 --> 00:00:06,000
            Later cue
            """.trimIndent()
        check(SubtitleFetcher.convertVttToSrt(vtt)?.trim() == expected) {
            "VTT→SRT conversion must number cues and use comma milliseconds"
        }
        check(SubtitleFetcher.convertVttToSrt("WEBVTT\n\nno cues here") == null) {
            "non-cue payload must be reported as unconvertible"
        }
        check(SubtitleFetcher.extensionOf("https://host/caption?fmt=vtt") == "vtt") {
            "fallback extension must come from the real served URL"
        }
        check(SubtitleFetcher.extensionOf("https://host/caption.srv3") == "srv3") {
            "fallback must record the real extension"
        }
    }

    fun checkFormatKeys() {
        check(FormatKey.parse(FormatKey.BEST) == null) { "best must not parse as a stream key" }
        check(FormatKey.parse("v:18") == FormatKey.Parsed("18", null)) {
            "muxed key grammar drift"
        }
        check(FormatKey.parse("v:401+a:140") == FormatKey.Parsed("401", "140")) {
            "merge key grammar drift"
        }
        check(FormatKey.parse("vp9-720") == null) { "labels must never be accepted as keys" }
    }

    fun checkHttpClassification() {
        check(ErrorMapper.classifyHttp(429) == FailureCode.throttled) { "429 must be throttled" }
        check(ErrorMapper.classifyHttp(ErrorMapper.HTTP_FORBIDDEN) == FailureCode.throttled) { "403 must be throttled" }
        check(ErrorMapper.classifyHttp(503) == FailureCode.network) { "503 must be network" }
        check(ErrorMapper.classifyHttp(404) == FailureCode.format) { "404 must be format" }
    }

    fun checkFixtureEngineInterchangeability(root: File = FixtureJson.root()) {
        val engine = FixtureMediaEngine(root)
        INSPECTIONS.forEach { name ->
            check(engine.inspectFixture(name) == FixtureJson.inspection(name, root)) {
                "$name: FixtureMediaEngine must return the frozen DTOs unchanged"
            }
        }
        check(engine.version() == ENGINE_VERSION) { "version() must report the engine version" }
    }
}
