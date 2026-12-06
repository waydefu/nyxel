package io.github.waydefu.nyxel.download

import io.github.waydefu.nyxel.core.*
import io.github.waydefu.nyxel.testing.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class DownloadRunnerTest {
    @TempDir lateinit var tmp: File
    private val id = DownloadId("a")
    private val store = InMemoryDownloadStore(listOf(rec("a", DownloadState.Queued)))
    private val engine = FakeMediaEngine()
    private val library = FakeMediaLibrary()
    private val log = RecordingAppLog()
    private var now = 0L

    private fun runner() = DownloadRunner(engine, store, library, log, { File(tmp, it.value).also { d -> d.mkdirs() } }, { now })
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
        DownloadRunner(engine, stale, library, log, { workDir().also { it.mkdirs() } }, { now }).run(id)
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
        DownloadRunner(engine, store, library, log, { workDir() }, { t = it.next(); t }).run(id)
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
}
