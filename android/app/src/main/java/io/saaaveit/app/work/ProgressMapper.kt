package io.saaaveit.app.work

import io.saaaveit.app.data.db.DownloadJobEntity

/**
 * Desktop progress rule (bridge `_on_video_percent` / `_start_subtitle_leg`):
 * video owns 0-85 when a subtitle leg is pending, 0-100 otherwise; the
 * subtitle leg enters at 85. The bar may only ever move forward.
 */
object ProgressMapper {
    const val SUBTITLE_ENTRY_PERCENT = 85
    private const val FULL_PERCENT = 100

    fun videoPercent(
        raw: Int,
        subtitleWanted: Boolean,
    ): Int {
        val ceiling = if (subtitleWanted) SUBTITLE_ENTRY_PERCENT else FULL_PERCENT
        return (raw.coerceIn(0, FULL_PERCENT) * ceiling) / FULL_PERCENT
    }

    fun monotonic(
        previous: Int,
        next: Int,
    ): Int = maxOf(previous.coerceIn(0, FULL_PERCENT), next.coerceIn(0, FULL_PERCENT))

    fun afterVideoOk(subtitleWanted: Boolean): Int = if (subtitleWanted) SUBTITLE_ENTRY_PERCENT else FULL_PERCENT

    fun finalPercent(
        anyLegOk: Boolean,
        current: Int,
    ): Int = if (anyLegOk) FULL_PERCENT else current.coerceIn(0, FULL_PERCENT)

    fun isIndeterminate(stage: String): Boolean = stage == DownloadJobEntity.STAGE_PREPARING || stage == DownloadJobEntity.STAGE_MERGING
}
