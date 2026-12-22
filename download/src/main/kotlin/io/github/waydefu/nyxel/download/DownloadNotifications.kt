package io.github.waydefu.nyxel.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import io.github.waydefu.nyxel.core.*
import io.github.waydefu.nyxel.ui.R as UiR
import io.github.waydefu.nyxel.ui.messageRes

/** What a progress notification shows; text only, no Android. [stage] is null while the file is being saved. */
data class ProgressText(val percent: Int?, val bytes: String?, val stage: Stage?)

fun progressText(s: DownloadState): ProgressText =
    if (s == DownloadState.Publishing) ProgressText(null, null, null) else progressText((s as? DownloadState.Running)?.progress)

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

/** [onCancel] is called for the notification's cancel button, on the main thread. */
class DownloadNotifications(private val context: Context, private val onCancel: (DownloadId) -> Unit) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    // Registered in code, so the manifest gets no new component: the button only exists while a worker keeps us alive.
    private val cancelReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            intent.data?.schemeSpecificPart?.let { onCancel(DownloadId(it)) }
        }
    }

    init {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.download_channel_name), NotificationManager.IMPORTANCE_LOW),
        )
        val cancels = IntentFilter(ACTION_CANCEL).apply { addDataScheme(DATA_SCHEME) }
        context.registerReceiver(cancelReceiver, cancels, Context.RECEIVER_NOT_EXPORTED)
    }

    fun progress(record: DownloadRecord): Notification {
        val t = progressText(record.state)
        val stage = context.getString(
            when (t.stage) {
                Stage.DOWNLOADING -> R.string.download_stage_downloading
                Stage.MERGING -> R.string.download_stage_merging
                Stage.CONVERTING -> R.string.download_stage_converting
                Stage.EMBEDDING -> R.string.download_stage_embedding
                Stage.UPDATING_ENGINE -> R.string.download_stage_updating_engine
                null -> R.string.download_stage_saving
            },
        )
        val line = listOfNotNull(if (t.stage == Stage.DOWNLOADING) t.percent?.let { "$it%" } else stage, t.bytes).joinToString("  ")
        val b = builder(record)
            .setContentText(line)
            .setOngoing(true)
            .setProgress(100, t.percent ?: 0, t.percent == null || t.stage != Stage.DOWNLOADING)
        if (record.state.isCancellable) b.addAction(cancelAction(record.id))
        return b.build()
    }

    fun showProgress(record: DownloadRecord) = manager.notify(notificationId(record.id), progress(record))

    fun showResult(record: DownloadRecord) {
        val b = builder(record).setAutoCancel(true)
        when (val s = record.state) {
            is DownloadState.Completed -> {
                val view = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(Uri.parse(s.media.contentUri), mimeFor(record.kind))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                b.setContentText(context.getString(R.string.download_completed))
                    .setContentIntent(PendingIntent.getActivity(context, 0, view, PENDING_FLAGS))
            }
            is DownloadState.Failed -> b.setContentText(context.getString(s.failure.kind.messageRes()))
            else -> return
        }
        manager.notify(resultNotificationId(record.id), b.build())
    }

    /** Tapping opens the app, unless the caller sets something better. */
    private fun builder(record: DownloadRecord): Notification.Builder {
        val b = Notification.Builder(context, CHANNEL)
            .setSmallIcon(UiR.drawable.nyxel_mark)
            .setContentTitle(record.media.title)
        context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.let { b.setContentIntent(PendingIntent.getActivity(context, 0, it, PENDING_FLAGS)) }
        return b
    }

    private fun cancelAction(id: DownloadId): Notification.Action {
        // The id is in the data, not an extra: PendingIntents that differ only in extras are the same one.
        val intent = Intent(ACTION_CANCEL, Uri.fromParts(DATA_SCHEME, id.value, null)).setPackage(context.packageName)
        val pending = PendingIntent.getBroadcast(context, 0, intent, PENDING_FLAGS)
        return Notification.Action.Builder(null, context.getString(R.string.download_cancel), pending).build()
    }

    companion object {
        const val CHANNEL = "downloads"
        private const val ACTION_CANCEL = "io.github.waydefu.nyxel.CANCEL_DOWNLOAD"
        private const val DATA_SCHEME = "download"
        private const val PENDING_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}
