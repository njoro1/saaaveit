package io.saaaveit.app.ui.download

import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.domain.model.LegOutcome
import io.saaaveit.app.ui.theme.Tokens

/**
 * Compatibility alias for the shared enum now frozen in `navigation/Routes.kt`.
 *
 * Keeping the alias in this package means authored tests and previews that refer
 * to `DownloadPrimaryAction` without an import keep compiling; there is still
 * exactly one enum declaration. New code should import
 * `io.saaaveit.app.navigation.DownloadPrimaryAction` directly.
 */
typealias DownloadPrimaryAction = io.saaaveit.app.navigation.DownloadPrimaryAction

/**
 * Pure display helpers shared by the screen and its tests. No Compose imports
 * here so ViewModel unit tests can use them without a UI test rule.
 */
@Suppress("TooManyFunctions")
object DownloadFormatting {
    /** Bytes -> B / KB / MB / GB, matching the desktop file-size column. */
    fun formatBytes(bytes: Long?): String {
        if (bytes == null) return "—"
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return "${round1(kb)} KB"
        val mb = kb / 1024.0
        if (mb < 1024) return "${round1(mb)} MB"
        return "${round1(mb / 1024.0)} GB"
    }

    private fun round1(value: Double): String =
        if (value >= 100.0) {
            value.toLong().toString()
        } else {
            String.format(java.util.Locale.US, "%.1f", value)
        }

    /** Seconds -> `m:ss`, or `h:mm:ss` for long videos; `—` when unknown. */
    fun formatDuration(seconds: Int): String {
        if (seconds <= 0) return "—"
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) "$h:%02d:%02d".format(m, s) else "$m:%02d".format(s)
    }

    /** Display name for a language code's base language (e.g. `es` -> "Spanish"). */
    fun languageLabel(code: String): String {
        val base = code.substringBefore('-').substringBefore('_').lowercase()
        if (base.isBlank()) return ""
        return java.util.Locale(base).getDisplayLanguage(java.util.Locale.ENGLISH).ifBlank { base.uppercase() }
    }

    /** True when [code]'s base language is English. */
    fun isEnglishLanguage(code: String): Boolean =
        code.substringBefore('-').substringBefore('_').equals("en", ignoreCase = true)

    /** Friendly codec label for dropdowns, chips and table rows. */
    fun codecLabel(codec: String): String =
        when (codec.lowercase()) {
            "av1" -> "AV1"
            "vp9" -> "VP9"
            "h264", "h.264" -> "H.264"
            "best" -> "Best (any)"
            "" -> "Unknown"
            else -> codec.uppercase()
        }

    /** Friendly resolution label; 0 is the frozen "Best" sentinel. */
    fun resolutionLabel(height: Int): String = if (height == 0) "Best" else "${height}p"

    /** Stage narration from `DownloadJobEntity.STAGE_*` wire values. */
    fun stageLabel(
        stage: String,
        indeterminate: Boolean,
    ): String =
        when (stage) {
            DownloadJobEntity.STAGE_PREPARING -> "Preparing…"
            DownloadJobEntity.STAGE_VIDEO -> "Downloading video…"
            DownloadJobEntity.STAGE_AUDIO -> "Downloading audio…"
            DownloadJobEntity.STAGE_MERGING -> "Merging audio and video…"
            DownloadJobEntity.STAGE_SUBTITLE -> "Downloading subtitle…"
            DownloadJobEntity.STAGE_DONE -> "Complete"
            "" -> "Idle"
            else -> "Working…"
        }

    /** `"" | ok | failed | cancelled | skipped` -> the one StatusMark vocabulary. */
    fun outcomeMark(outcome: String): Tokens.StatusMarkState =
        when (outcome) {
            LegOutcome.OK.wireValue -> Tokens.StatusMarkState.OK
            LegOutcome.FAILED.wireValue -> Tokens.StatusMarkState.ERROR
            // Desktop maps cancelled to an open ring and skipped to a closed ring.
            LegOutcome.CANCELLED.wireValue -> Tokens.StatusMarkState.UNCHECKED
            LegOutcome.SKIPPED.wireValue -> Tokens.StatusMarkState.NA
            else -> Tokens.StatusMarkState.UNCHECKED
        }

    /** Raw outcome word shown beside the mark, never as colour alone. */
    fun outcomeWord(outcome: String): String = outcome.ifEmpty { "not started" }

    /**
     * Human label for a SAF tree URI: the decoded document name
     * (`content://…/tree/primary%3AMovies` -> `Movies`), never the raw URI.
     */
    fun folderDisplayName(uri: String): String {
        if (uri.isBlank()) return "No folder selected"
        val segment = uri.substringAfterLast('/')
        val decoded =
            runCatching { java.net.URLDecoder.decode(segment, "UTF-8") }.getOrDefault(segment)
        return decoded
            .substringAfterLast(':')
            .substringAfterLast('/')
            .ifBlank { decoded }
            .ifBlank { uri }
    }

    /** True only for a remote URL: such a value must never be an Image model. */
    fun isRemoteThumbnail(value: String): Boolean =
        value.startsWith("http://", ignoreCase = true) ||
            value.startsWith("https://", ignoreCase = true)
}
