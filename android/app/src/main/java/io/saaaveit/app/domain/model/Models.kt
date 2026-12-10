package io.saaaveit.app.domain.model

/*
 * Shared, implementation-free shapes for the frozen Wave-0 contracts.
 *
 * These are plain Kotlin data classes on purpose: the W0 contract branch does
 * not own a Gradle build, so nothing here requires kotlinx.serialization or
 * Room. JSON field names mirror the recorded desktop fixtures (camelCase) and
 * are documented per type; if C0 adds the serialization plugin, annotating
 * these classes is an additive contract patch, not a behavioural change.
 */

/**
 * One row of the codec x resolution format matrix.
 *
 * The desktop UI used a yt-dlp `-f` string here. Android uses [key] instead so
 * that a retry replays exactly the streams that were committed to the job,
 * with no string parsing and no dependence on what the form currently shows.
 */
data class FormatOption(
    /**
     * Stable, opaque stream selector persisted as `DownloadJobEntity.formatSelector`.
     *
     * Grammar: `v:<itag>` for a single stream, `v:<videoItag>+a:<audioItag>`
     * when an ffmpeg mux is required (e.g. `v:401+a:140`), and `best` for the
     * synthesised "Best (any)" row. Treat it as a token: never derive it from
     * [label], never parse it to make a download decision, and never rewrite
     * it after enqueue. Unknown/new shapes must be accepted and replayed.
     */
    val key: String,
    /** Codec family id: `av1`, `vp9` or `h264`; `best` for the synthetic row. */
    val codec: String,
    /** Height in pixels; 0 means audio-only, unknown, or the "Best" row. */
    val height: Int,
    /** Container extension, e.g. `mp4`, `webm`. Empty when unknown. */
    val ext: String,
    /** Nominal frames per second; null when the host does not report one. */
    val fps: Int?,
    /** Byte size from the host or a content-length probe; null when unknown. */
    val sizeBytes: Long?,
    /** True when the stream is video-only and needs a separate audio mux. */
    val mergeRequired: Boolean,
    /** Human label shown in the format table ("Best (any)", "VP9 720p", ...). */
    val label: String,
)

/** Manual vs auto-generated subtitle tracks are different files for one language. */
enum class SubtitleKind(val wireValue: String) {
    MANUAL("manual"),
    AUTO("auto"),
    ;

    companion object {
        const val WIRE_MANUAL = "manual"
        const val WIRE_AUTO = "auto"
    }
}

/**
 * One subtitle track served for the current video.
 *
 * [code] alone is NOT a selection: the desktop resolves a code by taking the
 * first matching track, which silently turns an auto-generated track into the
 * manual one when both exist. Android carries [code] **and** [kind] from
 * inspection through the job, the engine request and history. Persist
 * [selectionId] wherever a single column is required.
 *
 * `live_chat` tracks are excluded by the engine; `isOriginal` is derived from
 * the video's own language so the Settings "Original language" default works.
 */
data class SubtitleTrack(
    /** Language code as served, e.g. `en`, `ja`. Never used alone as a key. */
    val code: String,
    /** Display language name, e.g. "Japanese". */
    val name: String,
    /** `manual` or `auto` — the second half of the selection identity. */
    val kind: SubtitleKind,
    /** Ready-rendered label, e.g. "Japanese · auto". */
    val label: String,
    /** True when [code] matches the video's declared original language. */
    val isOriginal: Boolean,
) {
    /** Composite selection id (`code|kind`) used by the subtitle picker. */
    val selectionId: String
        get() = "$code|${kind.wireValue}"
}

/**
 * Result of `MediaEngine.inspect`. Field names match the desktop inspection
 * payload so recorded fixtures can be mapped field by field.
 */
data class InspectionResult(
    val title: String,
    val videoId: String,
    /** Remote http(s) URL; UI must cache it locally before displaying it. */
    val thumbnail: String,
    /** Seconds; 0 when unknown (live streams report no finite duration). */
    val duration: Int,
    val uploader: String,
    /** Service-declared original language code; empty when unknown. */
    val language: String,
    /** Available codec ids in preference order, e.g. [av1, vp9, h264]. */
    val codecs: List<String>,
    /** Available heights, descending; includes 0 when "Best" is offered. */
    val resolutions: List<Int>,
    /** Full matrix plus the synthesised Best row. */
    val formats: List<FormatOption>,
    /** Manual first within a language, auto second; `live_chat` excluded. */
    val subtitleTracks: List<SubtitleTrack>,
    /** Engine suggestion for preselection; null means "None — video only". */
    val defaultSubtitleTrack: SubtitleTrack?,
)

/** Best-effort post-download codec/height check used for the `[warn]` notice. */
data class VideoProbe(
    val codec: String,
    val height: Int,
)

/** Everything the engine needs to run the video leg of a committed job. */
data class VideoRequest(
    /** Page URL, not the direct media URL. */
    val url: String,
    /** [FormatOption.key] committed at enqueue time, replayed verbatim on retry. */
    val formatKey: String,
    /** Absolute app-private staging directory for this job (real filesystem path). */
    val stagingDir: String,
    /** Output basename without extension, from the filename template. */
    val outBaseName: String,
    /** Expected stream metadata (desktop `expect` blob); "" when none. */
    val expectJson: String,
    /** Human format label, used only for engine log context. Empty when unknown. */
    val formatLabel: String = "",
)

/** Everything the engine needs to run the subtitle leg of a committed job. */
data class SubtitleRequest(
    /** Page URL, not the direct subtitle URL. */
    val url: String,
    /** Language code — always paired with [kind]. */
    val code: String,
    /** Manual or auto; both halves are required to fetch the right file. */
    val kind: SubtitleKind,
    /** Absolute app-private staging directory for this job. */
    val stagingDir: String,
    /** Output basename without extension. */
    val outBaseName: String,
    /** Ready-rendered track label, used only for engine log context. */
    val subtitleLabel: String = "",
)

/** `kind` column of `DownloadJobEntity`: a full job or a subtitle-only job. */
enum class JobKind(val wireValue: String) {
    VIDEO("video"),
    SUBTITLE("subtitle"),
}

/** Settings `defaultSubtitleMode` (plan §6.3). */
enum class DefaultSubtitleMode(val wireValue: String) {
    NONE("none"),
    ORIGINAL("original"),
    MANUAL("manual"),
    AUTO("auto"),
    ;

    companion object {
        const val WIRE_NONE = "none"
        const val WIRE_ORIGINAL = "original"
        const val WIRE_MANUAL = "manual"
        const val WIRE_AUTO = "auto"
    }
}

/** Settings `theme` (plan §6.3). */
enum class AppTheme(val wireValue: String) {
    DARK("dark"),
    LIGHT("light"),
}

/** Settings `accent`: six picker choices, cobalt is the brand default (Theme.qml). */
enum class AccentName(val wireValue: String) {
    COBALT("cobalt"),
    IRIS("iris"),
    AZURE("azure"),
    MINT("mint"),
    AMBER("amber"),
    ROSE("rose"),
}

/**
 * What a retry of a terminal job should re-run.
 *
 * There are exactly three cases; any other terminal state falls into the
 * third one. Workstream B's `RetryJobUseCase` must implement all three and
 * must guard against an identical pending/running job before inserting.
 *
 *  1. [SUBTITLE_ONLY] — video leg `ok`, subtitle leg `failed`/`cancelled`
 *     (and the job wanted a subtitle). Insert a new job with
 *     `kind = "subtitle"`, clear `formatSelector`/`formatLabel`/`expectJson`
 *     and keep the subtitle code+kind. Re-fetching a good video wastes
 *     bandwidth and would overwrite a saved file.
 *  2. [VIDEO_ONLY] — subtitle leg `ok`, video leg `failed`/`cancelled`.
 *     Insert a new job with the same video picks but `subtitleLegWanted =
 *     false` and the subtitle fields cleared, so the saved `.srt` is not
 *     fetched again.
 *  3. [SAME_PICKS] — fully failed or cancelled (neither leg saved), or any
 *     other retryable terminal state. Re-insert the same kind with the same
 *     committed format key and subtitle track.
 *
 * A fully successful job is not retryable at all; there is no fourth mode.
 */
enum class RetryMode {
    SUBTITLE_ONLY,
    VIDEO_ONLY,
    SAME_PICKS,
}
