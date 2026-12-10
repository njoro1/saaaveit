package io.saaaveit.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.saaaveit.app.domain.model.JobKind
import io.saaaveit.app.domain.model.LegOutcome
import io.saaaveit.app.domain.model.RetryMode

private fun isBadOutcome(value: String): Boolean = value == LegOutcome.FAILED.wireValue || value == LegOutcome.CANCELLED.wireValue

/**
 * One committed download with the two independent legs and their outcomes.
 *
 * Mirrors desktop `QueueJob` field for field (plan §6.1) so retry semantics are
 * identical: every pick is snapshotted at enqueue time and nothing reads the
 * live form. `saveTreeUri` is a SAF tree URI, never a filesystem path.
 *
 * The `retryable` and `partial` facts are derived in Kotlin because they depend
 * on the terminal state plus both leg outcomes; storing them would allow them
 * to drift from the outcomes they describe.
 */
@Entity(tableName = "download_jobs")
data class DownloadJobEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val url: String = "",
    val videoId: String = "",
    val title: String = "",
    val thumbnailUrl: String = "",
    val durationSec: Long = 0L,
    /** `video` or `subtitle` — see [JobKind]. */
    val kind: String = "video",
    val codec: String = "best",
    val resolution: String = "best",
    /**
     * Stable stream key from `FormatOption.key`, e.g. `v:401+a:140`.
     * Formerly the yt-dlp `-f` selector; [formatKey] is a read-only alias for
     * callers that use the engine's vocabulary.
     */
    @ColumnInfo(name = "formatSelector")
    val formatSelector: String = "",
    val formatLabel: String = "",
    /** Expected-stream metadata blob from the desktop `expect` dict; "" = none. */
    val expectJson: String = "",
    /** Basename without extension, rendered from the filename template. */
    val outBaseName: String = "",
    /** SAF tree URI the final files are copied to; persistable permission required. */
    val saveTreeUri: String = "",
    val subtitleLang: String = "",
    /** `manual` or `auto` — stored alongside [subtitleLang] by design. */
    val subtitleKind: String = "",
    val subtitleLabel: String = "",
    val subtitleLegWanted: Boolean = false,
    /** `queued`, `running`, `done`, `failed`, `cancelled` — see companion constants. */
    val state: String = "queued",
    /** `preparing`, `video`, `audio`, `merging`, `subtitle`, `done`, or "". */
    val stage: String = "",
    val progress: Int = 0,
    /** `"" | ok | failed | cancelled | skipped` — see [LegOutcome]. */
    val videoOutcome: String = "",
    /** `"" | ok | failed | cancelled | skipped` — see [LegOutcome]. */
    val subtitleOutcome: String = "",
    /** Content URI of the published video file; "" until the SAF copy succeeds. */
    val savedVideoUri: String = "",
    /** Content URI of the published subtitle file; "" until the SAF copy succeeds. */
    val savedSubtitleUri: String = "",
    val error: String = "",
    /** Engine `[warn]` lines surfaced as a human note. */
    val notice: String = "",
    /** Serialised status lines for this job; powers the in-app log. */
    val statusLog: String = "",
    val createdAt: Long = 0L,
) {
    /** Engine-side name for [formatSelector]. */
    val formatKey: String get() = formatSelector

    val isTerminal: Boolean
        get() = state == STATE_DONE || state == STATE_FAILED || state == STATE_CANCELLED

    /**
     * Terminal row that still has work worth doing again.
     * A fully saved job is a record, not a task; a partial success is retryable.
     */
    val retryable: Boolean
        get() =
            isTerminal &&
                when (state) {
                    STATE_DONE -> isBadOutcome(videoOutcome) || isBadOutcome(subtitleOutcome)
                    else -> true
                }

    /** Exactly one leg saved and the other failed or cancelled. */
    val partial: Boolean
        get() =
            (videoOutcome == LegOutcome.OK.wireValue && isBadOutcome(subtitleOutcome)) ||
                (subtitleOutcome == LegOutcome.OK.wireValue && isBadOutcome(videoOutcome))

    /** Which of the three frozen retry cases applies, or null when not retryable. */
    val retryMode: RetryMode?
        get() {
            if (!retryable) return null
            val subtitleMissing =
                subtitleLegWanted &&
                    isBadOutcome(subtitleOutcome) &&
                    (kind == JobKind.SUBTITLE.wireValue || videoOutcome == LegOutcome.OK.wireValue)
            if (subtitleMissing) return RetryMode.SUBTITLE_ONLY
            val videoMissing =
                subtitleLegWanted &&
                    isBadOutcome(videoOutcome) &&
                    subtitleOutcome == LegOutcome.OK.wireValue
            if (videoMissing) return RetryMode.VIDEO_ONLY
            return RetryMode.SAME_PICKS
        }

    companion object {
        const val STATE_QUEUED = "queued"
        const val STATE_RUNNING = "running"
        const val STATE_DONE = "done"
        const val STATE_FAILED = "failed"
        const val STATE_CANCELLED = "cancelled"

        val TERMINAL_STATES: List<String> =
            listOf(STATE_DONE, STATE_FAILED, STATE_CANCELLED)
        val ACTIVE_STATES: List<String> = listOf(STATE_QUEUED, STATE_RUNNING)

        const val STAGE_PREPARING = "preparing"
        const val STAGE_VIDEO = "video"
        const val STAGE_AUDIO = "audio"
        const val STAGE_MERGING = "merging"
        const val STAGE_SUBTITLE = "subtitle"
        const val STAGE_DONE = "done"

        /** Identity for the duplicate-job guard: same video, stream and track. */
        fun duplicateKey(job: DownloadJobEntity): String =
            listOf(job.videoId.ifEmpty { job.url }, job.formatSelector, job.subtitleLang)
                .joinToString(separator = "|")
    }
}

/** A saved file in the library, capped at 200 entries and deduped by URI. */
@Entity(
    tableName = "history",
    primaryKeys = ["uri"],
    indices = [Index(value = ["whenEpoch"])],
)
data class HistoryEntity(
    /** Final content URI; the library's dedupe key. */
    val uri: String,
    /** `video` or `subtitle` — see [JobKind]. */
    val kind: String,
    val title: String,
    val videoId: String,
    val url: String,
    /** Format label for video rows, track label for subtitle rows. */
    val detail: String,
    val sizeBytes: Long,
    val durationSec: Long,
    /** Epoch milliseconds; newest first. */
    val whenEpoch: Long,
) {
    companion object {
        const val MAX_ENTRIES = 200
    }
}
