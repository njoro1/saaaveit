package io.saaaveit.app.util

/**
 * Port of the desktop filename-template rules (app/bridge.py `render_template`).
 *
 * yt-dlp is not on Android, so the template is rendered here: `%(title)s`,
 * `%(id)s` and `%(ext)s` are the only fields this app knows. An unknown field
 * stays **literal** — silently dropping it would hide a typo from the person
 * who typed it. The Settings preview renders with a sample video; the enqueue
 * path renders the committed title/id into `DownloadJobEntity.outBaseName`
 * (an extensionless basename, because the engine appends the real extension).
 */
object FilenameTemplate {
    const val DEFAULT = "%(title)s [%(id)s]"

    /** Same sample values as `_TEMPLATE_SAMPLE_FIELDS` on desktop. */
    const val SAMPLE_TITLE = "How Compilers Turn Code into Machines"
    const val SAMPLE_ID = "c0mP1l3r"
    const val SAMPLE_EXT = "mp4"

    private val FIELD = Regex("%\\((\\w+)\\)s")

    /** Values for one render. Unknown keys are left for [render] to preserve. */
    data class Values(
        val title: String = "",
        val id: String = "",
        val ext: String = "",
    )

    /**
     * Full display name, including an extension.
     *
     * Desktop appends `.mp4` when the template has no `%(ext)s`; keep that
     * behaviour so a saved template previews exactly as it did on desktop.
     */
    fun render(
        template: String,
        values: Values,
    ): String {
        val source = if (template.isBlank()) DEFAULT else template.trim()
        val filled =
            FIELD.replace(source) { match ->
                when (match.groupValues[1]) {
                    "title" -> values.title
                    "id" -> values.id
                    "ext" -> values.ext
                    else -> match.value
                }
            }
        return if (source.contains("%(ext)s")) {
            filled
        } else {
            "$filled.$SAMPLE_EXT"
        }
    }

    /** Settings preview: the template filled with the desktop sample video. */
    fun preview(template: String): String =
        render(
            template,
            Values(SAMPLE_TITLE, SAMPLE_ID, SAMPLE_EXT),
        )

    /**
     * Extensionless basename for `VideoRequest.outBaseName` /
     * `SubtitleRequest.outBaseName`. The engine decides the real extension.
     *
     * A `%(ext)s` field is removed rather than expanded: the staged file may be
     * `.webm` or `.vtt`, and the final SAF document keeps the actual extension.
     */
    fun renderBase(
        template: String,
        title: String,
        id: String,
    ): String {
        val source = if (template.isBlank()) DEFAULT else template.trim()
        val filled =
            FIELD.replace(source) { match ->
                when (match.groupValues[1]) {
                    "title" -> title
                    "id" -> id
                    "ext" -> ""
                    else -> match.value
                }
            }
        // `%(id)s.%(ext)s` must not leave a dangling dot behind.
        return filled.replace(Regex("\\.\\s*$"), "").trimEnd()
    }
}
