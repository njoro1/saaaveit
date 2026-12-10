package io.saaaveit.app.work

import io.saaaveit.app.data.db.DownloadJobEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressMapperTest {
    @Test
    fun video_owns_zero_to_eighty_five_when_a_subtitle_is_pending() {
        assertEquals(0, ProgressMapper.videoPercent(0, true))
        assertEquals(42, ProgressMapper.videoPercent(50, true))
        assertEquals(85, ProgressMapper.videoPercent(100, true))
    }

    @Test
    fun video_owns_zero_to_one_hundred_without_a_subtitle() {
        assertEquals(50, ProgressMapper.videoPercent(50, false))
        assertEquals(100, ProgressMapper.videoPercent(100, false))
    }

    @Test
    fun progress_never_moves_backwards_and_stays_in_range() {
        assertEquals(50, ProgressMapper.monotonic(50, 42))
        assertEquals(85, ProgressMapper.monotonic(85, 10))
        assertEquals(0, ProgressMapper.monotonic(-5, -10))
        assertEquals(100, ProgressMapper.monotonic(99, 200))
    }

    @Test
    fun subtitle_enters_at_eighty_five_and_a_saved_file_finishes_at_one_hundred() {
        assertEquals(85, ProgressMapper.afterVideoOk(true))
        assertEquals(100, ProgressMapper.afterVideoOk(false))
        assertEquals(100, ProgressMapper.finalPercent(true, 85))
        assertEquals(85, ProgressMapper.finalPercent(false, 85))
    }

    @Test
    fun preparing_and_merging_are_indeterminate() {
        assertTrue(ProgressMapper.isIndeterminate(DownloadJobEntity.STAGE_PREPARING))
        assertTrue(ProgressMapper.isIndeterminate(DownloadJobEntity.STAGE_MERGING))
        assertFalse(ProgressMapper.isIndeterminate(DownloadJobEntity.STAGE_VIDEO))
        assertFalse(ProgressMapper.isIndeterminate(DownloadJobEntity.STAGE_SUBTITLE))
    }
}
