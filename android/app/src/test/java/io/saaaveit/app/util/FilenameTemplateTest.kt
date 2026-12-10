package io.saaaveit.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class FilenameTemplateTest {
    @Test
    fun the_default_template_previews_like_desktop() {
        assertEquals("How Compilers Turn Code into Machines [c0mP1l3r].mp4", FilenameTemplate.preview(""))
        assertEquals(
            "How Compilers Turn Code into Machines [c0mP1l3r].mp4",
            FilenameTemplate.preview(FilenameTemplate.DEFAULT),
        )
    }

    @Test
    fun known_fields_are_rendered_and_ext_is_not_doubled() {
        val values = FilenameTemplate.Values("Title", "abc123", "webm")
        assertEquals("Title [abc123].webm", FilenameTemplate.render("%(title)s [%(id)s].%(ext)s", values))
        assertEquals("abc123.webm", FilenameTemplate.render("%(id)s.%(ext)s", values))
    }

    @Test
    fun an_unknown_field_stays_literal() {
        val values = FilenameTemplate.Values("Title", "abc123", "mp4")
        assertEquals("Title-abc123-%(uploader)s.mp4", FilenameTemplate.render("%(title)s-%(id)s-%(uploader)s", values))
    }

    @Test
    fun a_blank_template_falls_back_to_the_default() {
        assertEquals("Title [abc123].mp4", FilenameTemplate.render("  ", FilenameTemplate.Values("Title", "abc123", "mp4")))
    }

    @Test
    fun render_base_is_extensionless_for_the_engine() {
        assertEquals("Title [abc123]", FilenameTemplate.renderBase("%(title)s [%(id)s]", "Title", "abc123"))
        assertEquals("abc123", FilenameTemplate.renderBase("%(id)s.%(ext)s", "Title", "abc123"))
        assertEquals(
            "Title-%(uploader)s",
            FilenameTemplate.renderBase("%(title)s-%(uploader)s", "Title", "abc123"),
        )
    }
}
