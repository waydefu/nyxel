package io.github.waydefu.nyxel.download

import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.waydefu.nyxel.core.*
import kotlinx.coroutines.flow.first
import java.util.UUID

const val MAX_CONCURRENT = 2
const val WORK_TAG = "nyxel-download"
const val KEY_ID = "id"

fun workNameOf(id: DownloadId) = "download-${id.value}"

/** Pure pump decision: unique-work names to enqueue now (docs/ARCHITECTURE.md §5). */
fun pumpPlan(records: List<DownloadRecord>, maxConcurrent: Int): List<String> =
    pickNext(records, maxConcurrent).map(::workNameOf)

/** [DownloadController] on WorkManager. The store stays the source of truth; work is only the runner. */
class WorkManagerDownloadController(
    private val store: DownloadStore,
    private val work: WorkManager,
    private val workDirs: WorkDirs,
    private val clock: () -> Long,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) : DownloadController {

    override suspend fun enqueue(request: DownloadRequest, media: MediaSnapshot): DownloadId {
        val id = DownloadId(newId())
        store.insert(DownloadRecord(id, request.url, request.choice, media, DownloadState.Queued, clock()))
        pump()
        return id
    }

    override suspend fun retry(id: DownloadId) {
        store.transition(id, DownloadEvent.Retry)
        pump()
    }

    override suspend fun cancel(id: DownloadId) {
        // Refused while the file is being saved: stopping the work then would lose track of a file that gets saved anyway.
        if (store.transition(id, DownloadEvent.Cancel) == null) return
        stopAndDiscard(id)
        pump()
    }

    override suspend fun remove(id: DownloadId) {
        store.transition(id, DownloadEvent.Cancel) // first, so a runner that is just finishing no longer publishes
        // Still being saved: it is about to complete and can be removed a moment later.
        if (store.get(id)?.state == DownloadState.Publishing) return
        store.delete(id)
        stopAndDiscard(id)
        pump()
    }

    /** A running worker also discards when it stops; this covers queued and failed items, which have no worker. */
    private suspend fun stopAndDiscard(id: DownloadId) {
        work.cancelUniqueWork(workNameOf(id))
        workDirs.discard(id)
    }

    /**
     * Also called by workers when they finish and by [DownloadReconciler]. APPEND_OR_REPLACE: a retry that lands while the
     * old work is still finishing runs right after it instead of being dropped; a duplicate append finds the record no
     * longer Queued and the worker ends without a trace.
     */
    suspend fun pump() {
        val records = store.observeActive().first()
        for (id in pickNext(records, MAX_CONCURRENT)) {
            val request = OneTimeWorkRequestBuilder<DownloadWorker>()
                .setInputData(workDataOf(KEY_ID to id.value))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .addTag(WORK_TAG)
                .addTag(workNameOf(id))
                .build()
            work.enqueueUniqueWork(workNameOf(id), ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
