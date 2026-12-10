package io.saaaveit.app.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ForegroundInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.domain.model.LegOutcome
import javax.inject.Inject

/** Pure description of a notification; the Android bridge turns it into one. */
data class NotificationAction(
    val label: String,
    val kind: Kind,
    val uri: String = "",
) {
    enum class Kind { CANCEL, OPEN }
}

data class NotificationSpec(
    val id: Int,
    val channel: String,
    val title: String,
    val text: String,
    val stage: String,
    /** Progress while ongoing; null = indeterminate sweep. Final (non-ongoing)
     * specs draw no bar regardless. */
    val percent: Int?,
    val ongoing: Boolean,
    /** Completion specs swap the static download glyph for a check. */
    val doneIcon: Boolean = false,
    val actions: List<NotificationAction> = emptyList(),
    val contentUri: String = "",
)

/** Injectable so permission gating and channel creation can be tested on the JVM. */
interface NotificationBridge {
    fun createChannels()

    fun canPost(): Boolean

    fun post(spec: NotificationSpec): Boolean

    fun buildForegroundInfo(spec: NotificationSpec): ForegroundInfo
}

interface Notifier {
    /** Used by `CoroutineWorker.setForegroundAsync` on every progress change. */
    fun foregroundInfo(job: DownloadJobEntity): ForegroundInfo

    /** Completion / failure notifications are permission-gated. */
    fun completion(job: DownloadJobEntity): Boolean

    fun failure(job: DownloadJobEntity): Boolean
}

/**
 * Notification rules for the serialised lane (plan §7.7): one foreground
 * notification with stage + percent + Cancel, and a plain final notification
 * on completion (no actions, no progress bar); failures that still saved a
 * file keep an Open action. Posting is gated on POST_NOTIFICATIONS.
 */
class DownloadNotifier
    @Inject
    constructor(
        private val bridge: NotificationBridge,
    ) : Notifier {
        init {
            bridge.createChannels()
        }

        override fun foregroundInfo(job: DownloadJobEntity): ForegroundInfo = bridge.buildForegroundInfo(foregroundSpec(job))

        override fun completion(job: DownloadJobEntity): Boolean = bridge.post(completionSpec(job))

        override fun failure(job: DownloadJobEntity): Boolean = bridge.post(failureSpec(job))

        fun canPost(): Boolean = bridge.canPost()

        fun foregroundSpec(job: DownloadJobEntity): NotificationSpec =
            NotificationSpec(
                id = FOREGROUND_ID,
                channel = CHANNEL_PROGRESS,
                title = job.title.ifBlank { job.url },
                text = stageText(job),
                stage = job.stage,
                percent = if (isIndeterminate(job.stage)) null else job.progress.coerceIn(0, 99),
                ongoing = true,
                actions = listOf(NotificationAction("Cancel", NotificationAction.Kind.CANCEL)),
                contentUri = job.savedVideoUri.ifBlank { job.savedSubtitleUri },
            )

        fun completionSpec(job: DownloadJobEntity): NotificationSpec =
            NotificationSpec(
                id = notificationId(job),
                channel = CHANNEL_COMPLETE,
                title = "Download complete",
                text = jobMessage(job),
                stage = DownloadJobEntity.STAGE_DONE,
                percent = null,
                ongoing = false,
                doneIcon = true,
                contentUri = job.savedVideoUri.ifBlank { job.savedSubtitleUri },
            )

        fun failureSpec(job: DownloadJobEntity): NotificationSpec {
            val title =
                if (job.state == DownloadJobEntity.STATE_CANCELLED) {
                    "Download cancelled"
                } else {
                    "Download failed"
                }
            return NotificationSpec(
                id = notificationId(job),
                channel = CHANNEL_COMPLETE,
                title = title,
                text = jobMessage(job),
                stage = job.stage,
                percent = null,
                ongoing = false,
                // A partial success still offers Open for the file that landed.
                actions = openActions(job),
                contentUri = job.savedVideoUri.ifBlank { job.savedSubtitleUri },
            )
        }

        private fun openActions(job: DownloadJobEntity): List<NotificationAction> =
            buildList {
                if (job.savedVideoUri.isNotBlank()) {
                    add(NotificationAction("Open video", NotificationAction.Kind.OPEN, job.savedVideoUri))
                }
                if (job.savedSubtitleUri.isNotBlank()) {
                    add(NotificationAction("Open subtitle", NotificationAction.Kind.OPEN, job.savedSubtitleUri))
                }
            }

        /** Desktop's stage narration, minus the raw engine lines. */
        fun stageText(job: DownloadJobEntity): String =
            when (job.stage) {
                DownloadJobEntity.STAGE_PREPARING -> "Preparing video download…"
                DownloadJobEntity.STAGE_VIDEO -> "Downloading video…"
                DownloadJobEntity.STAGE_AUDIO -> "Fetching audio…"
                DownloadJobEntity.STAGE_MERGING -> "Merging formats…"
                DownloadJobEntity.STAGE_SUBTITLE -> "Fetching the ${job.subtitleLang} subtitle track…"
                else -> job.title.ifBlank { job.url }
            }

        /** Port of bridge `_job_message`: partial results keep their error reason. */
        fun jobMessage(job: DownloadJobEntity): String {
            val saved =
                buildList {
                    if (job.videoOutcome == LegOutcome.OK.wireValue) add("video")
                    if (job.subtitleOutcome == LegOutcome.OK.wireValue) {
                        add("subtitle (${job.subtitleLang})")
                    }
                }
            var message =
                if (saved.isNotEmpty()) {
                    "Saved ${saved.joinToString(" and ")}."
                } else if (job.state == DownloadJobEntity.STATE_CANCELLED) {
                    "Download cancelled."
                } else {
                    "Download failed."
                }
            if (job.error.isNotBlank()) {
                val reason =
                    job.error.lineSequence().firstOrNull().orEmpty()
                        .split(Regex("\\s+")).filter { it.isNotBlank() }.joinToString(" ").take(200)
                if (reason.isNotBlank()) {
                    message += if (saved.isNotEmpty()) " — $reason" else " $reason"
                }
            }
            return message
        }

        private fun isIndeterminate(stage: String): Boolean =
            stage == DownloadJobEntity.STAGE_PREPARING || stage == DownloadJobEntity.STAGE_MERGING

        private fun notificationId(job: DownloadJobEntity): Int = (job.id % 100_000L).toInt() + 10_000

        companion object {
            const val CHANNEL_PROGRESS = "downloads_progress"
            const val CHANNEL_COMPLETE = "downloads_complete"
            const val FOREGROUND_ID = 4101
            const val ACTION_CANCEL = "io.saaaveit.app.action.CANCEL_DOWNLOAD"
        }
    }

/** Builds real Android notifications; no test depends on framework stubs. */
class AndroidNotificationBridge
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : NotificationBridge {
        override fun createChannels() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = NotificationManagerCompat.from(context)
            manager.createNotificationChannel(
                NotificationChannel(
                    DownloadNotifier.CHANNEL_PROGRESS,
                    "Download progress",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    DownloadNotifier.CHANNEL_COMPLETE,
                    "Download finished",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }

        override fun canPost(): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

        override fun post(spec: NotificationSpec): Boolean {
            if (!canPost()) return false
            NotificationManagerCompat.from(context).notify(spec.id, build(spec))
            return true
        }

        override fun buildForegroundInfo(spec: NotificationSpec): ForegroundInfo {
            val notification = build(spec)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ForegroundInfo(
                    spec.id,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                ForegroundInfo(spec.id, notification)
            }
        }

        private fun build(spec: NotificationSpec): Notification {
            val builder =
                NotificationCompat.Builder(context, spec.channel)
                    .setContentTitle(spec.title)
                    .setContentText(spec.text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(spec.text))
                    // Never android.R.drawable.stat_sys_download: on some ROMs
                    // that framework drawable is animated, so even a finished
                    // notification's status icon pulses forever. Ours are static.
                    .setSmallIcon(
                        if (!spec.ongoing && spec.doneIcon) {
                            io.saaaveit.app.R.drawable.ic_stat_done
                        } else {
                            io.saaaveit.app.R.drawable.ic_stat_download
                        },
                    )
                    .setOngoing(spec.ongoing)
                    .setAutoCancel(!spec.ongoing)
                    .setCategory(if (spec.ongoing) Notification.CATEGORY_PROGRESS else Notification.CATEGORY_SERVICE)

            // Progress only while downloading; final notifications draw no
            // bar (a null percent there must not sweep indeterminately).
            if (spec.ongoing) {
                builder.setProgress(100, spec.percent ?: 0, spec.percent == null)
            }

            spec.contentUri.takeIf { it.isNotBlank() }?.let { uri ->
                launchIntent(uri)?.let { builder.setContentIntent(it) }
            }
            for (action in spec.actions) {
                val pending =
                    when (action.kind) {
                        NotificationAction.Kind.CANCEL -> cancelIntent(spec.id)
                        NotificationAction.Kind.OPEN -> openIntent(action.uri, spec.id)
                    }
                builder.addAction(io.saaaveit.app.R.drawable.ic_stat_download, action.label, pending)
            }
            return builder.build()
        }

        private fun cancelIntent(requestCode: Int): android.app.PendingIntent {
            val intent = Intent(DownloadNotifier.ACTION_CANCEL).setPackage(context.packageName)
            return android.app.PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun openIntent(
            uri: String,
            requestCode: Int,
        ): android.app.PendingIntent? {
            val intent =
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(Uri.parse(uri), SafCopy.mimeTypeFor(uri.substringAfterLast('.', "")))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            return try {
                android.app.PendingIntent.getActivity(
                    context,
                    requestCode,
                    intent,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
                )
            } catch (error: Exception) {
                null
            }
        }

        private fun launchIntent(uri: String): android.app.PendingIntent? {
            val intent =
                context.packageManager.getLaunchIntentForPackage(context.packageName)
                    ?: Intent(Intent.ACTION_VIEW, Uri.parse(uri))
            return try {
                android.app.PendingIntent.getActivity(
                    context,
                    DownloadNotifier.FOREGROUND_ID,
                    intent,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
                )
            } catch (error: Exception) {
                null
            }
        }
    }
