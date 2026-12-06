package io.github.waydefu.nyxel.download

import io.github.waydefu.nyxel.core.*
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.io.File

/** The whole download flow (docs/ARCHITECTURE.md §4) without Android, so it runs on the JVM with fakes. */
class DownloadRunner(
    private val engine: MediaEngine,
    private val store: DownloadStore,
    private val library: MediaLibrary,
    private val log: AppLog,
    private val workDirFor: (DownloadId) -> File,
    private val clock: () -> Long,
) {
    suspend fun run(id: DownloadId) {
        val record = store.get(id) ?: return
        // Only one work per id runs at a time, so Running/Publishing here means the system stopped the previous attempt
        // (e.g. network lost) and WorkManager is re-running it: requeue, then start; partial files resume.
        if (record.state is DownloadState.Running || record.state == DownloadState.Publishing) {
            store.transition(id, DownloadEvent.Interrupted)
        }
        if (store.transition(id, DownloadEvent.Started) == null) {
            log.info(TAG, "skip ${id.value}: not startable from ${record.state}")
            return
        }
        val workDir = workDirFor(id)
        var lastWriteMs = Long.MIN_VALUE
        var lastStage: Stage? = null
        var terminal = false
        try {
            engine.download(record.request(), workDir).collect { e ->
                when (e) {
                    is EngineEvent.Progress -> {
                        val now = clock()
                        if (e.stage != lastStage || now - lastWriteMs >= THROTTLE_MS) {
                            lastStage = e.stage
                            lastWriteMs = now
                            store.transition(id, DownloadEvent.Progressed(e))
                        }
                    }
                    else -> { terminal = true; handleEnd(record, e) }
                }
            }
            if (!terminal) fail(id, Failure(FailureKind.UNKNOWN, "engine ended without a result", true))
        } catch (e: CancellationException) {
            throw e // user cancel (state already Cancelled) or worker stopped (left Running, reconciler requeues)
        } catch (e: Exception) {
            fail(id, Failure(FailureKind.UNKNOWN, e.javaClass.simpleName, true))
        } finally {
            withContext(NonCancellable) {
                when (store.get(id)?.state) {
                    is DownloadState.Completed, DownloadState.Cancelled -> workDir.deleteRecursively()
                    else -> Unit // Failed keeps partial files so retry resumes
                }
            }
        }
    }

    private suspend fun handleEnd(record: DownloadRecord, e: EngineEvent) {
        val id = record.id
        when (e) {
            is EngineEvent.Failed -> fail(id, e.failure)
            is EngineEvent.Finished -> {
                store.transition(id, DownloadEvent.EngineFinished)
                val file = e.files.maxByOrNull { it.length() }
                    ?: return fail(id, Failure(FailureKind.UNKNOWN, "engine finished with no files", true))
                when (val r = library.publish(file, PublishMeta(record.kind, record.media.title, file.extension))) {
                    is Outcome.Ok -> store.transition(id, DownloadEvent.Published(r.value))
                    is Outcome.Err -> fail(id, r.failure)
                }
            }
            is EngineEvent.Progress -> Unit
        }
    }

    private suspend fun fail(id: DownloadId, failure: Failure) {
        log.error(TAG, "${id.value} failed: ${failure.kind} ${failure.detail.orEmpty()}")
        store.transition(id, DownloadEvent.Failed(failure))
    }

    companion object {
        const val THROTTLE_MS = 500L
        private const val TAG = "DownloadRunner"
    }
}
