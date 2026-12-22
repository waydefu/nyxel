package io.github.waydefu.nyxel.download

import io.github.waydefu.nyxel.core.*
import io.github.waydefu.nyxel.testing.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.CountDownLatch

class DownloadRunnerTest {
    @TempDir lateinit var tmp: File
    private val id = DownloadId("a")
    private val store = InMemoryDownloadStore(listOf(rec("a", DownloadState.Queued)))
    private val engine = FakeMediaEngine()
    private val library = FakeMediaLibrary()
    private val log = RecordingAppLog()
    private var now = 0L

    private var free = Long.MAX_VALUE

    private fun runner(library: MediaLibrary = this.library, clock: () -> Long = { now }) =
        DownloadRunner(engine, store, library, log, WorkDirs(tmp), clock) { it <= free }
    private fun workDir() = File(tmp, "a")
    private fun events() = store.applied.map { it.second }
    private fun file(name: String, size: Int) = File(workDir().apply { mkdirs() }, name).also { it.writeBytes(ByteArray(size)) }

    @Test fun happyPathPublishesLargestFileAndDeletesWorkDir() = runTest {
        val small = file("a.jpg", 1); val big = file("v.mp4", 10)
        engine.script = listOf(prog(), EngineEvent.Finished(listOf(small, big)))
        runner().run(id)
        assertTrue(store.state(id) is DownloadState.Completed)
        assertEquals(listOf("Started", "Progressed", "EngineFinished", "Published"), events().map { it::class.simpleName })
        assertEquals(PublishMeta(MediaKind.VIDEO, "Title a", "mp4"), library.published.single().second)
        assertEquals(big, library.published.single().first)
        assertFalse(workDir().exists())
    }

    @Test fun rerunAfterSystemStopRequeuesAndCompletes() = runTest {
        val stale = InMemoryDownloadStore(listOf(rec("a", DownloadState.Running(prog()))))
        engine.script = listOf(EngineEvent.Finished(listOf(file("v.mp4", 3))))
        DownloadRunner(engine, stale, library, log, WorkDirs(tmp), { now }) { true }.run(id)
        assertTrue(stale.state(id) is DownloadState.Completed)
        assertEquals("Interrupted", stale.applied.first().second::class.simpleName)
    }

    @Test fun engineFailureFailsAndKeepsWorkDir() = runTest {
        file("x.part", 1)
        val f = Failure(FailureKind.NETWORK, "x", true)
        engine.script = listOf(EngineEvent.Failed(f))
        runner().run(id)
        assertEquals(DownloadState.Failed(f), store.state(id))
        assertTrue(workDir().exists())
    }

    @Test fun publishErrFails() = runTest {
        val f = Failure(FailureKind.STORAGE_FULL, null, false)
        library.result = Outcome.Err(f)
        engine.script = listOf(EngineEvent.Finished(listOf(file("v.mp4", 3))))
        runner().run(id)
        assertEquals(DownloadState.Failed(f), store.state(id))
        assertTrue(workDir().exists())
    }

    @Test fun cancelDuringDownloadWritesNoFailedAndStopsEngine() = runTest {
        file("x.part", 1)
        engine.script = listOf(prog(), prog(f = 0.9f))
        engine.blockAt = 1
        val job = launch(Dispatchers.Default) { runner().run(id) }
        while (!engine.reachedBlock) delay(5)
        store.transition(id, DownloadEvent.Cancel)
        job.cancelAndJoin()
        assertEquals(DownloadState.Cancelled, store.state(id))
        assertTrue(events().none { it is DownloadEvent.Failed })
        assertEquals(1, engine.stopped)
        assertFalse(workDir().exists())
    }

    @Test fun systemStopLeavesRunningWithoutFailed() = runTest {
        engine.script = listOf(prog())
        engine.blockAt = 0
        val job = launch(Dispatchers.Default) { runner().run(id) }
        while (!engine.reachedBlock) delay(5)
        job.cancelAndJoin()
        assertTrue(store.state(id) is DownloadState.Running)
        assertTrue(events().none { it is DownloadEvent.Failed })
    }

    @Test fun progressIsThrottledTo500ms() = runTest {
        var t = 0L
        val ticks = listOf(0L, 100L, 499L, 500L, 600L, 1000L)
        engine.script = ticks.map { prog() } + EngineEvent.Finished(listOf(file("v.mp4", 1)))
        val it = ticks.iterator()
        runner(clock = { t = it.next(); t }).run(id)
        // writes at 0, 500, 1000
        assertEquals(3, events().count { e -> e is DownloadEvent.Progressed })
    }

    @Test fun stageChangeBypassesThrottle() = runTest {
        engine.script = listOf(prog(), prog(Stage.MERGING), prog(Stage.MERGING), EngineEvent.Finished(listOf(file("v.mp4", 1))))
        runner().run(id) // clock frozen at 0
        assertEquals(2, events().count { it is DownloadEvent.Progressed })
    }

    @Test fun alreadyCancelledDoesNotStart() = runTest {
        store.transition(id, DownloadEvent.Cancel)
        engine.script = listOf(EngineEvent.Finished(listOf(file("v.mp4", 1))))
        runner().run(id)
        assertTrue(engine.downloads.isEmpty())
        assertEquals(DownloadState.Cancelled, store.state(id))
    }

    /** A duplicate append of a finished download: false, so the worker does not announce it a second time. */
    @Test fun finishedDownloadIsNotRunAgain() = runTest {
        engine.script = listOf(EngineEvent.Finished(listOf(file("v.mp4", 1))))
        assertTrue(runner().run(id))
        assertFalse(runner().run(id))
        assertFalse(runner().run(DownloadId("gone")))
        assertEquals(1, engine.downloads.size)
    }

    /** Like MediaStoreLibrary.publish: a blocking copy that ignores cancellation. */
    private class BlockingLibrary : MediaLibrary {
        val entered = CountDownLatch(1)
        val go = CountDownLatch(1)
        var saved = 0
        override suspend fun publish(file: File, meta: PublishMeta): Outcome<SavedMedia> = withContext(Dispatchers.IO) {
            entered.countDown(); go.await(); saved++
            Outcome.Ok(SavedMedia("content://x", "x", 1))
        }
        override suspend fun delete(media: SavedMedia): Outcome<Unit> = Outcome.Ok(Unit)
    }

    @Test fun workStoppedWhileSavingStillCompletesOnce() = runTest {
        val saving = BlockingLibrary()
        engine.script = listOf(EngineEvent.Finished(listOf(file("v.mp4", 1))))
        val job = launch(Dispatchers.Default) { runner(library = saving).run(id) }
        withContext(Dispatchers.IO) { saving.entered.await() }
        assertFalse(store.state(id)!!.isCancellable)
        job.cancel(); saving.go.countDown(); job.join()
        assertTrue(store.state(id) is DownloadState.Completed)
        assertFalse(workDir().exists())
        DownloadReconciler(store, WorkDirs(tmp), { emptySet() }) {}.reconcile() // next app start
        runner(library = saving).run(id)
        assertEquals(1, saving.saved)
    }

    @Test fun cancelledJustBeforeSavingSavesNothing() = runTest {
        engine.script = listOf(prog(), EngineEvent.Finished(listOf(file("v.mp4", 1))))
        engine.blockAt = 1
        val job = launch(Dispatchers.Default) { runner().run(id) }
        while (!engine.reachedBlock) delay(5)
        store.transition(id, DownloadEvent.Cancel); engine.release(); job.join()
        assertTrue(library.published.isEmpty())
        assertFalse(workDir().exists())
    }

    private val refused = EngineEvent.Failed(Failure(FailureKind.SITE_FAILED, "HTTP Error 403", true))

    @Test fun refusedDownloadUpdatesEngineAndTriesOnceMore() = runTest {
        engine.updateResult = Outcome.Ok(EngineUpdate("1", "2", true))
        engine.scripts += listOf(refused)
        engine.scripts += listOf(EngineEvent.Finished(listOf(file("v.mp4", 1))))
        runner().run(id)
        assertTrue(store.state(id) is DownloadState.Completed)
        assertEquals(1, engine.updates)
        assertTrue(events().any { (it as? DownloadEvent.Progressed)?.progress?.stage == Stage.UPDATING_ENGINE })
    }

    @Test fun refusedAgainAfterUpdateFailsWithoutLooping() = runTest {
        engine.updateResult = Outcome.Ok(EngineUpdate("1", "2", true))
        engine.script = listOf(refused)
        runner().run(id)
        assertEquals(DownloadState.Failed(refused.failure), store.state(id))
        assertEquals(2, engine.downloads.size)
        assertEquals(1, engine.updates)
    }

    @Test fun outdatedButNothingNewerDoesNotAdviseAnUpdate() = runTest {
        engine.script = listOf(EngineEvent.Failed(Failure(FailureKind.ENGINE_OUTDATED, "nsig", false)))
        runner().run(id)
        assertEquals(DownloadState.Failed(Failure(FailureKind.SITE_FAILED, "nsig", true)), store.state(id))
        assertEquals(1, engine.downloads.size)
    }

    @Test fun engineIsNotReplacedUnderAnotherRunningDownload() = runTest {
        store.insert(rec("b", DownloadState.Running()))
        engine.script = listOf(refused)
        runner().run(id)
        assertEquals(0, engine.updates)
        assertEquals(DownloadState.Failed(refused.failure), store.state(id))
    }

    @Test fun otherFailuresDoNotUpdateTheEngine() = runTest {
        engine.script = listOf(EngineEvent.Failed(Failure(FailureKind.NETWORK, null, true)))
        runner().run(id)
        assertEquals(0, engine.updates)
    }

    @Test fun notEnoughSpaceFailsBeforeDownloading() = runTest {
        store.delete(id)
        store.insert(rec("a", DownloadState.Queued).let { it.copy(media = it.media.copy(estimatedBytes = 1000)) })
        file("v.part", 400) // already on disk, so not needed again
        free = 1599
        runner().run(id)
        assertEquals(FailureKind.STORAGE_FULL, (store.state(id) as DownloadState.Failed).failure.kind)
        assertTrue(engine.downloads.isEmpty())
        store.transition(id, DownloadEvent.Retry)
        free = 1600
        engine.script = listOf(EngineEvent.Finished(listOf(file("v.mp4", 1))))
        runner().run(id)
        assertTrue(store.state(id) is DownloadState.Completed)
    }
}
