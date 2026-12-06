package io.github.waydefu.nyxel.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import io.github.waydefu.nyxel.core.*
import io.github.waydefu.nyxel.ui.messageRes

/** What a progress notification shows; text only, no Android. */
data class ProgressText(val percent: Int?, val bytes: String?, val stage: Stage)

fun progressText(p: EngineEvent.Progress?): ProgressText {
    val percent = p?.fraction?.let { (it * 100).toInt().coerceIn(0, 100) }
    val done = p?.bytesDone
    val total = p?.bytesTotal
    val bytes = when {
        done != null && total != null -> "${mb(done)} / ${mb(total)}"
        done != null -> mb(done)
        else -> null
    }
    return ProgressText(percent, bytes, p?.stage ?: Stage.DOWNLOADING)
}

private fun mb(b: Long) = String.format(java.util.Locale.ROOT, "%.1f MB", b / 1_048_576.0)

fun mimeFor(kind: MediaKind) = if (kind == MediaKind.AUDIO) "audio/*" else "video/*"

fun notificationId(id: DownloadId) = id.value.hashCode()
/** Result notifications use a different id because the foreground one disappears when the work ends. */
fun resultNotificationId(id: DownloadId) = notificationId(id).inv()

class DownloadNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.download_channel_name), NotificationManager.IMPORTANCE_LOW),
        )
    }

    fun progress(record: DownloadRecord): Notification {
        val t = progressText((record.state as? DownloadState.Running)?.progress)
        val stage = context.getString(
            when (t.stage) {
                Stage.DOWNLOADING -> R.string.download_stage_downloading
                Stage.MERGING -> R.string.download_stage_merging
                Stage.CONVERTING -> R.string.download_stage_converting
                Stage.EMBEDDING -> R.string.download_stage_embedding
            },
        )
        val line = listOfNotNull(if (t.stage == Stage.DOWNLOADING) t.percent?.let { "$it%" } else stage, t.bytes).joinToString("  ")
        return Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(record.media.title)
            .setContentText(line)
            .setOngoing(true)
            .setProgress(100, t.percent ?: 0, t.percent == null || t.stage != Stage.DOWNLOADING)
            .build()
    }

    fun showProgress(record: DownloadRecord) = manager.notify(notificationId(record.id), progress(record))

    fun showResult(record: DownloadRecord) {
        val b = Notification.Builder(context, CHANNEL).setContentTitle(record.media.title).setAutoCancel(true)
        when (val s = record.state) {
            is DownloadState.Completed -> {
                val view = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(Uri.parse(s.media.contentUri), mimeFor(record.kind))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                b.setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentText(context.getString(R.string.download_completed))
                    .setContentIntent(PendingIntent.getActivity(context, 0, view, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
            is DownloadState.Failed -> b.setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentText(context.getString(s.failure.kind.messageRes()))
            else -> return
        }
        manager.notify(resultNotificationId(record.id), b.build())
    }

    companion object { const val CHANNEL = "downloads" }
}
