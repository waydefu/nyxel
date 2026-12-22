package io.github.waydefu.nyxel.download

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import io.github.waydefu.nyxel.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/** Only Android glue; the flow is in [DownloadRunner]. Always succeeds: the outcome lives in the store. */
class DownloadWorker(
    context: Context,
    params: WorkerParameters,
    private val runner: DownloadRunner,
    private val store: DownloadStore,
    private val notifications: DownloadNotifications,
    private val pump: suspend () -> Unit,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val id = DownloadId(inputData.getString(KEY_ID) ?: return Result.success())
        val record = store.get(id) ?: return Result.success()
        try {
            // Not fatal: without the foreground promotion the system may stop us and the reconciler requeues.
            setForeground(ForegroundInfo(notificationId(id), notifications.progress(record), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        try {
            val ran = coroutineScope {
                val watcher = launch {
                    store.observeActive().mapNotNull { l -> l.firstOrNull { it.id == id } }
                        // The store also emits for changes of other downloads.
                        .distinctUntilChangedBy { progressText(it.state) }
                        .collect { notifications.showProgress(it) }
                }
                try { runner.run(id) } finally { watcher.cancel() }
            }
            // A duplicate append of a finished download (see WorkManagerDownloadController.pump) must not announce it again.
            if (ran) store.get(id)?.let { notifications.showResult(it) }
        } finally {
            withContext(NonCancellable) { pump() }
        }
        return Result.success()
    }
}

/** Register in `Configuration.Builder().setWorkerFactory(...)`; WorkManager cannot inject the dependencies itself. */
class DownloadWorkerFactory(
    private val runnerProvider: () -> DownloadRunner,
    private val store: DownloadStore,
    private val notifications: DownloadNotifications,
    private val pump: suspend () -> Unit,
) : WorkerFactory() {
    override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker? =
        if (workerClassName == DownloadWorker::class.java.name)
            DownloadWorker(appContext, workerParameters, runnerProvider(), store, notifications, pump)
        else null
}
