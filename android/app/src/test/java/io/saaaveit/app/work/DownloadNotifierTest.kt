package io.saaaveit.app.work

import androidx.work.ForegroundInfo
import io.mockk.mockk
import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.domain.model.LegOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadNotifierTest {
    private class Bridge(var allowed: Boolean = true) : NotificationBridge {
        var channelsCreated = 0
        val posted = mutableListOf<NotificationSpec>()
        var foregroundBuilt = 0

        override fun createChannels() {
            channelsCreated++
        }

        override fun canPost(): Boolean = allowed

        override fun post(spec: NotificationSpec): Boolean {
            if (!allowed) return false
            posted += spec
            return true
        }

        override fun buildForegroundInfo(spec: NotificationSpec): ForegroundInfo {
            foregroundBuilt++
            return mockk(relaxed = true)
        }
    }

    @Test
    fun channels_are_created_when_the_notifier_is_constructed() {
        val bridge = Bridge()
        DownloadNotifier(bridge)
        assertEquals(1, bridge.channelsCreated)
    }

    @Test
    fun foreground_notification_is_ongoing_with_cancel_and_indeterminate_preparing() {
        val bridge = Bridge()
        val notifier = DownloadNotifier(bridge)
        val job = testJob(11).copy(
            state = DownloadJobEntity.STATE_RUNNING,
            stage = DownloadJobEntity.STAGE_PREPARING,
            progress = 0,
        )

        val spec = notifier.foregroundSpec(job)
        assertEquals(DownloadNotifier.FOREGROUND_ID, spec.id)
        assertEquals(DownloadNotifier.CHANNEL_PROGRESS, spec.channel)
        assertTrue(spec.ongoing)
        assertEquals(null, spec.percent)
        assertEquals(listOf(NotificationAction.Kind.CANCEL), spec.actions.map { it.kind })
        notifier.foregroundInfo(job)
        assertEquals(1, bridge.foregroundBuilt)
    }

    @Test
    fun progress_is_capped_at_ninety_nine_and_merging_is_indeterminate() {
        val notifier = DownloadNotifier(Bridge())
        val job = testJob(12).copy(stage = DownloadJobEntity.STAGE_VIDEO, progress = 100)
        assertEquals(99, notifier.foregroundSpec(job).percent)

        val merging = job.copy(stage = DownloadJobEntity.STAGE_MERGING)
        assertEquals(null, notifier.foregroundSpec(merging).percent)
    }

    @Test
    fun completion_has_no_open_actions_and_no_progress_bar() {
        val bridge = Bridge()
        val notifier = DownloadNotifier(bridge)
        val job = testJob(13).copy(
            state = DownloadJobEntity.STATE_DONE,
            videoOutcome = LegOutcome.OK.wireValue,
            subtitleOutcome = LegOutcome.OK.wireValue,
            savedVideoUri = "content://documents/video.mp4",
            savedSubtitleUri = "content://documents/subtitle.srt",
        )

        assertTrue(notifier.completion(job))
        val spec = bridge.posted.single()
        assertEquals(DownloadNotifier.CHANNEL_COMPLETE, spec.channel)
        assertTrue(spec.actions.isEmpty())
        assertEquals(null, spec.percent)
        assertFalse(spec.ongoing)
        assertEquals("Saved video and subtitle (ja).", spec.text)
        assertEquals("content://documents/video.mp4", spec.contentUri)
    }

    @Test
    fun partial_completion_keeps_the_error_reason_without_open_action() {
        val bridge = Bridge()
        val notifier = DownloadNotifier(bridge)
        val job = testJob(14).copy(
            state = DownloadJobEntity.STATE_DONE,
            videoOutcome = LegOutcome.OK.wireValue,
            subtitleOutcome = LegOutcome.FAILED.wireValue,
            savedVideoUri = "content://documents/video.mp4",
            error = "throttled: HTTP 429 from the host",
        )

        assertTrue(notifier.completion(job))
        val spec = bridge.posted.single()
        assertTrue(spec.actions.isEmpty())
        assertEquals("Saved video. — throttled: HTTP 429 from the host", spec.text)
    }

    @Test
    fun posting_is_permission_gated() {
        val bridge = Bridge(allowed = false)
        val notifier = DownloadNotifier(bridge)
        assertFalse(notifier.canPost())
        assertFalse(notifier.completion(testJob(15)))
        assertFalse(notifier.failure(testJob(16)))
        assertTrue(bridge.posted.isEmpty())
    }

    @Test
    fun a_cancelled_job_uses_the_cancelled_notification_copy() {
        val bridge = Bridge()
        val notifier = DownloadNotifier(bridge)
        val job = testJob(17).copy(
            state = DownloadJobEntity.STATE_CANCELLED,
            videoOutcome = LegOutcome.CANCELLED.wireValue,
        )
        notifier.failure(job)
        assertEquals("Download cancelled", bridge.posted.single().title)
    }
}
