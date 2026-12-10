package io.saaaveit.app.ui.components

/**
 * Semantics/test tags mirroring the desktop `objectName`s so Compose UI tests
 * assert the same concepts as `tests/test_downloader_ui.py`. Every shared
 * control tags itself with one of these; screen workstreams can append a route
 * qualifier with [forSurface].
 */
object ComponentTags {
    private const val PREFIX = "saaaveit:"

    const val CARD = PREFIX + "card"
    const val BUTTON = PREFIX + "button"
    const val SWITCH = PREFIX + "switch"
    const val SEGMENTED = PREFIX + "segmented"
    const val SEGMENT = PREFIX + "segment"
    const val CHIP = PREFIX + "chip"
    const val PICKER = PREFIX + "picker"
    const val TEXT_FIELD = PREFIX + "textField"
    const val STATUS = PREFIX + "status"
    const val PROGRESS = PREFIX + "progress"
    const val EMPTY_STATE = PREFIX + "emptyState"
    const val SKELETON = PREFIX + "skeleton"
    const val DIALOG = PREFIX + "dialog"
    const val TOOLTIP = PREFIX + "tooltip"

    /** Named surfaces from the desktop app; screens can reuse these verbatim. */
    object Surface {
        const val VIDEO = "videoCard"
        const val FORMAT = "formatCard"
        const val SUBTITLE = "subtitleCard"
        const val SAVE = "saveCard"
        const val FORMAT_TABLE = "formatTable"
        const val SUBTITLE_PICKER = "subtitleTrackPicker"
        const val ACTION_BAR = "actionBar"
        const val DOWNLOAD_BUTTON = "downloadButton"
        const val CANCEL_BUTTON = "cancelButton"
        const val INSPECT_BUTTON = "inspectButton"
        const val CLEAR_BUTTON = "clearButton"
        const val FOLDER_BUTTON = "changeFolderButton"
        const val PROGRESS_BAR = "downloadProgress"
    }

    fun forSurface(
        base: String,
        surface: String,
    ): String = "$base:$surface"
}
