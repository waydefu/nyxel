package io.github.waydefu.nyxel.download

import io.github.waydefu.nyxel.core.*
import kotlinx.coroutines.flow.first

/** Pure: Running/Publishing records with no RUNNING/ENQUEUED work were cut off by a process death. */
fun interruptedIds(records: List<DownloadRecord>, activeWork: Set<String>): List<DownloadId> =
    records.filter {
        (it.state is DownloadState.Running || it.state == DownloadState.Publishing) && workNameOf(it.id) !in activeWork
    }.map { it.id }

/** Call once at app start. [activeWorkNames] returns unique names of RUNNING/ENQUEUED work; [pump] restarts the queue. */
class DownloadReconciler(
    private val store: DownloadStore,
    private val workDirs: WorkDirs,
    private val activeWorkNames: suspend () -> Set<String>,
    private val pump: suspend () -> Unit,
) {
    suspend fun reconcile() {
        val records = store.observeActive().first()
        for (id in interruptedIds(records, activeWorkNames())) store.transition(id, DownloadEvent.Interrupted)
        // Partial files nobody can resume any more: the record is gone, or finished while the process was dying.
        workDirs.sweep { id ->
            when (store.get(id)?.state) {
                null, is DownloadState.Completed, DownloadState.Cancelled -> false
                else -> true
            }
        }
        pump()
    }
}

/** Unique-work names (`download-<id>`) of this module's RUNNING or ENQUEUED work, for [DownloadReconciler]. */
suspend fun androidx.work.WorkManager.activeDownloadWorkNames(): Set<String> =
    getWorkInfosByTagFlow(WORK_TAG).first()
        .filter { it.state == androidx.work.WorkInfo.State.RUNNING || it.state == androidx.work.WorkInfo.State.ENQUEUED }
        .flatMap { it.tags }.filter { it.startsWith("download-") }.toSet()
