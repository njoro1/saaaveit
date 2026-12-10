package io.saaaveit.app.work

import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SafCopyTest {
    private fun copier(operations: FakeSafOperations) =
        SafCopy(operations, UnconfinedTestDispatcher())

    private fun staged(): File =
        Files.createTempDirectory("saaaveit-saf").toFile().resolve("Title [id].mp4").also {
            it.writeBytes("0123456789".toByteArray())
        }

    @Test
    fun a_successful_copy_stores_the_document_uri_and_cleans_staging() = runTest {
        val operations = FakeSafOperations()
        val file = staged()
        val result = copier(operations).copy(
            SafCopyRequest(file, "content://tree", file.name, SafCopy.mimeTypeFor(file.name)),
        )

        assertTrue(result is SafCopyResult.Saved)
        assertEquals("content://doc/1", (result as SafCopyResult.Saved).uri)
        assertEquals(10L, result.sizeBytes)
        assertEquals("content://doc/1" to "Title [id].mp4", operations.created.single())
        assertEquals("0123456789", String(operations.written.getValue("content://doc/1")))
        assertFalse(file.exists())
    }

    @Test
    fun a_missing_permission_signals_repick_without_touching_the_document() = runTest {
        val operations = FakeSafOperations().also { it.granted = false }
        val file = staged()
        val result = copier(operations).copy(
            SafCopyRequest(file, "content://tree", file.name, "video/mp4"),
        )

        assertTrue(result is SafCopyResult.NeedsRepick)
        assertTrue(operations.created.isEmpty())
        assertTrue(file.exists())
    }

    @Test
    fun an_expiry_during_write_deletes_the_partial_document_and_staging() = runTest {
        val operations = FakeSafOperations().also { it.throwSecurityOnWrite = true }
        val file = staged()
        val result = copier(operations).copy(
            SafCopyRequest(file, "content://tree", file.name, "video/mp4"),
        )

        assertTrue(result is SafCopyResult.NeedsRepick)
        assertEquals(listOf("content://doc/1"), operations.deleted)
        assertFalse(file.exists())
    }

    @Test
    fun a_write_failure_deletes_the_partial_document() = runTest {
        val operations = FakeSafOperations().also { it.failWrite = true }
        val file = staged()
        val result = copier(operations).copy(
            SafCopyRequest(file, "content://tree", file.name, "video/mp4"),
        )

        assertTrue(result is SafCopyResult.Failed)
        assertEquals(listOf("content://doc/1"), operations.deleted)
        assertFalse(file.exists())
    }

    @Test
    fun a_failed_document_creation_cleans_the_staged_file() = runTest {
        val operations = FakeSafOperations().also { it.failCreate = true }
        val file = staged()
        val result = copier(operations).copy(
            SafCopyRequest(file, "content://tree", file.name, "video/mp4"),
        )

        assertTrue(result is SafCopyResult.Failed)
        assertFalse(file.exists())
    }

    @Test
    fun display_names_are_sanitised_and_mime_types_match_the_extension() {
        assertEquals("a_b_c.mp4", SafCopy.sanitize("a/b:c.mp4"))
        assertEquals("download", SafCopy.sanitize("   "))
        assertEquals("video/mp4", SafCopy.mimeTypeFor("movie.MP4"))
        assertEquals("video/webm", SafCopy.mimeTypeFor("movie.webm"))
        assertEquals("application/x-subrip", SafCopy.mimeTypeFor("track.srt"))
        assertEquals("text/vtt", SafCopy.mimeTypeFor("track.vtt"))
    }
}
