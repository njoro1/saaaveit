package io.saaaveit.app.ui.download

/**
 * Stable semantics hooks for the Download screen.
 *
 * Compose tests and the W4 TalkBack audit assert these concepts rather than
 * raw text where the text is dynamic. Names mirror the desktop `objectName`s
 * so the same facts are asserted on both platforms.
 */
object DownloadTestTags {
    const val SCREEN = "download_screen"
    const val HEADER = "download_header"
    const val STATUS_BANNER = "download_status_banner"

    // Video card
    const val VIDEO_CARD = "download_video_card"
    const val URL_FIELD = "download_url_field"
    const val URL_ACTION_BUTTON = "download_url_action_button"
    const val CLEAR_BUTTON = "download_clear_button"
    const val INSPECT_BUTTON = "download_inspect_button"
    const val INSPECT_LOADING = "download_inspect_loading"
    const val HERO = "download_hero"
    const val HERO_THUMB = "download_hero_thumb"
    const val HERO_TITLE = "download_hero_title"
    const val HERO_CHANNEL = "download_hero_channel"
    const val HERO_DURATION = "download_hero_duration"
    const val HERO_CHIPS = "download_hero_chips"
    const val INFO_ERROR = "download_info_error"

    // Format card
    const val FORMAT_CARD = "download_format_card"
    const val CODEC_DROPDOWN = "download_codec_dropdown"
    const val RESOLUTION_DROPDOWN = "download_resolution_dropdown"
    const val SELECTION_LINE = "download_selection_line"
    const val FORMAT_TABLE = "download_format_table"
    const val FORMAT_ROW_PREFIX = "download_format_row_"
    const val FORMAT_SKELETON = "download_format_skeleton"
    const val FORMAT_EMPTY = "download_format_empty"
    const val SELECTION_ERROR = "download_selection_error"
    const val CODEC_CHIP_PREFIX = "download_codec_chip_"
    const val QUALITY_CHIP_PREFIX = "download_quality_chip_"
    const val ALREADY_DOWNLOADED = "download_already_downloaded"
    const val OPEN_DOWNLOADED = "download_open_downloaded"
    const val FORMAT_HEADER = "download_format_header"
    const val SAVE_HEADER = "download_save_header"

    // Subtitle card
    const val SUBTITLE_CARD = "download_subtitle_card"
    const val TRACK_NONE = "download_track_none"
    const val TRACK_ENGLISH = "download_track_english"
    const val TRACK_MORE = "download_track_more"
    const val TRACK_NO_TRACKS = "download_track_no_tracks"
    const val TRACK_SUMMARY = "download_track_summary"
    const val FETCH_SUBTITLE_ONLY = "download_fetch_subtitle_only"

    // Save card
    const val SAVE_CARD = "download_save_card"
    const val FOLDER_ROW = "download_folder_row"
    const val FOLDER_CHANGE = "download_folder_change"
    const val FOLDER_OPEN = "download_folder_open"
    const val PROGRESS = "download_progress"
    const val STAGE_LINE = "download_stage_line"
    const val PERCENT = "download_percent"
    const val OUTCOME_VIDEO = "download_outcome_video"
    const val OUTCOME_SUBTITLE = "download_outcome_subtitle"
    const val OPEN_VIDEO = "download_open_video"
    const val OPEN_SUBTITLE = "download_open_subtitle"
    const val NOTICE = "download_notice"
    const val SAVE_EMPTY = "download_save_empty"

    // Pinned action bar
    const val ACTION_BAR = "download_action_bar"
    const val PRIMARY_ACTION = "download_primary_action"
    const val CANCEL_ACTION = "download_cancel_action"
    const val BLOCKED_REASON = "download_blocked_reason"
    const val FAILURE_BANNER = "download_failure_banner"
}
