package io.github.waydefu.nyxel.download

import io.github.waydefu.nyxel.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

/** The whole download flow (docs/ARCHITECTURE.md §4) without Android, so it runs on the JVM with fakes. */
class DownloadRunner(
    private val engine: MediaEngine,
    private val store: DownloadStore,
    private val library: MediaLibrary,
    private val log: AppLog,
    private val workDirs: WorkDirs,
    private val clock: () -> Long,
    /** False when that many more bytes do not fit on the device. */
    private val makeRoomFor: (Long) -> Boolean,
) {
    /** False when there was nothing to run: the record is gone, finished, or not queued. */
    suspend fun run(id: DownloadId): Boolean {
        val record = store.get(id) ?: return false
        // Only one work per id runs at a time, so Running/Publishing here means the system stopped the previous attempt
        // (e.g. network lost) and WorkManager is re-running it: requeue, then start; partial files resume.
        if (record.state is DownloadState.Running || record.state == DownloadState.Publishing) {
            store.transition(id, DownloadEvent.Interrupted)
        }
        if (store.transition(id, DownloadEvent.Started) == null) {
            log.info(TAG, "skip ${id.value}: not startable from ${record.state}")
            return false
        }
        try {
            attempt(record)
        } catch (e: CancellationException) {
            throw e // user cancel (state already Cancelled) or worker stopped (left Running, reconciler requeues)
        } catch (e: Exception) {
            fail(id, Failure(FailureKind.UNKNOWN, e.javaClass.simpleName, true))
        } finally {
            withContext(NonCancellable) {
                when (store.get(id)?.state) {
                    null, is DownloadState.Completed, DownloadState.Cancelled -> workDirs.discard(id)
                    else -> Unit // Failed keeps partial files so retry resumes
                }
            }
        }
        return true
    }

    private suspend fun attempt(record: DownloadRecord) {
        val id = record.id
        if (!hasSpace(record)) return fail(id, Failure(FailureKind.STORAGE_FULL, "not enough free space", true))
        when (val end = download(record)) {
            is EngineEvent.Finished -> publish(record, end)
            is EngineEvent.Failed -> {
                val remaining = updateEngineBecauseOf(id, end.failure) ?: when (val second = download(record)) {
                    is EngineEvent.Finished -> return publish(record, second)
                    is EngineEvent.Failed -> second.failure
                    is EngineEvent.Progress -> NO_RESULT
                }
                fail(id, remaining)
            }
            is EngineEvent.Progress -> fail(id, NO_RESULT)
        }
    }

    /** Collects one engine run, storing its progress; returns the last event, which is [EngineEvent.Progress] only for a broken engine. */
    private suspend fun download(record: DownloadRecord): EngineEvent {
        var lastWriteMs = Long.MIN_VALUE
        var lastStage: Stage? = null
        var end: EngineEvent = progress(Stage.DOWNLOADING)
        engine.download(record.request(), workDirs.of(record.id)).collect { e ->
            if (e is EngineEvent.Progress) {
                val now = clock()
                if (e.stage != lastStage || now - lastWriteMs >= THROTTLE_MS) {
                    lastStage = e.stage
                    lastWriteMs = now
                    store.transition(record.id, DownloadEvent.Progressed(e))
                }
            } else {
                end = e
            }
        }
        return end
    }

    /**
     * Null when a newer yt-dlp was installed, else the failure to report. Not while another download runs: the update
     * replaces files that process may still load code from.
     */
    private suspend fun updateEngineBecauseOf(id: DownloadId, failure: Failure): Failure? {
        if (!failure.kind.mayNeedEngineUpdate) return failure
        if (store.isEngineInUse(except = id)) return failure
        store.transition(id, DownloadEvent.Progressed(progress(Stage.UPDATING_ENGINE)))
        val remaining = engine.updateBecauseOf(failure)
        log.info(TAG, "${id.value} ${failure.kind}: ${if (remaining == null) "engine updated, trying again" else "no newer engine"}")
        return remaining
    }

    /** Merging and saving each hold a second copy for a while. Unknown sizes are not checked: ENOSPC still reports them. */
    private fun hasSpace(record: DownloadRecord): Boolean {
        val expected = record.media.estimatedBytes ?: return true
        val already = workDirs.of(record.id).walk().filter(File::isFile).sumOf(File::length)
        val missing = expected * 2 - already
        return missing <= 0 || makeRoomFor(missing)
    }

    private suspend fun publish(record: DownloadRecord, end: EngineEvent.Finished) {
        val id = record.id
        val file = end.files.maxByOrNull { it.length() }
            ?: return fail(id, Failure(FailureKind.UNKNOWN, "engine finished with no files", true))
        // Null: cancelled or removed in the meantime, so nothing may reach the gallery.
        if (store.transition(id, DownloadEvent.EngineFinished) == null) return
        // The copy cannot be interrupted, so neither may the note that it happened: otherwise the file is in the gallery,
        // the record still says Publishing (taking up a slot), and the next start downloads and saves it a second time.
        withContext(NonCancellable) {
            when (val r = library.publish(file, PublishMeta(record.kind, record.media.title, file.extension))) {
                is Outcome.Ok -> store.transition(id, DownloadEvent.Published(r.value))
                is Outcome.Err -> fail(id, r.failure)
            }
        }
    }

    private suspend fun fail(id: DownloadId, failure: Failure) {
        log.error(TAG, "${id.value} failed: ${failure.kind} ${failure.detail.orEmpty()}")
        store.transition(id, DownloadEvent.Failed(failure))
    }

    private fun progress(stage: Stage) = EngineEvent.Progress(stage, null, null, null, null, null)

    companion object {
        const val THROTTLE_MS = 500L
        private const val TAG = "DownloadRunner"
        private val NO_RESULT = Failure(FailureKind.UNKNOWN, "engine ended without a result", true)
    }
}
