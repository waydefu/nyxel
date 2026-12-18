package io.github.waydefu.nyxel.engine.ytdlp

import io.github.waydefu.nyxel.core.AudioPreset
import io.github.waydefu.nyxel.core.AuthContext
import io.github.waydefu.nyxel.core.DownloadRequest
import io.github.waydefu.nyxel.core.EngineEvent
import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.FormatChoice
import io.github.waydefu.nyxel.core.Outcome
import io.github.waydefu.nyxel.core.SourceUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class YtDlpEngineTest {
    private val url = SourceUrl.parse("https://www.youtube.com/watch?v=jNQXAC9IVRw")!!

    private class FakeCall(
        val args: List<String>,
        val processId: String?,
        val needsFfmpeg: Boolean,
        val hasOnLine: Boolean,
    )

    private class FakeRunner(
        private val handler: suspend (FakeCall, ((String) -> Unit)?) -> RunResult,
    ) : CommandRunner {
        val calls = mutableListOf<FakeCall>()
        val cancelled = mutableListOf<String>()
        var warmedUp = 0

        override suspend fun warmUp() { warmedUp++ }
        override suspend fun version(): String = "2026.12.12"
        override suspend fun updateStable(): Boolean = false

        override suspend fun run(
            args: List<String>,
            processId: String?,
            needsFfmpeg: Boolean,
            onLine: ((String) -> Unit)?,
        ): RunResult {
            val call = FakeCall(args, processId, needsFfmpeg, onLine != null)
            calls += call
            return handler(call, onLine)
        }

        override fun cancel(processId: String) { cancelled += processId }
    }

    @Test fun probeFastPathCachesJsonAndSkipsJsAndCallback(@TempDir dir: File) = runTest {
        val zooJson = fixture("zoo.json")
        val runner = FakeRunner { _, _ -> RunResult(0, zooJson, "") }
        val cache = ProbeInfoCache(File(dir, "cache"))
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, cache, ioDispatcher = d, parseDispatcher = d)

        val result = engine.probe(url)
        assertTrue(result is Outcome.Ok)
        assertEquals(1, runner.calls.size)
        val call = runner.calls.single()
        assertTrue("--no-js-runtimes" in call.args)
        assertFalse(call.needsFfmpeg)
        assertFalse(call.hasOnLine)
        assertNotNull(call.processId)
        assertTrue(runner.cancelled.isEmpty())
        assertNotNull(cache.get(url, AuthContext.None))
    }

    @Test fun probeFallsBackToJsOnFormatGone(@TempDir dir: File) = runTest {
        val zooJson = fixture("zoo.json")
        var n = 0
        val runner = FakeRunner { _, _ ->
            if (n++ == 0) RunResult(1, "", "ERROR: [youtube] Requested format is not available.")
            else RunResult(0, zooJson, "")
        }
        val cache = ProbeInfoCache(File(dir, "cache"))
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, cache, ioDispatcher = d, parseDispatcher = d)

        val result = engine.probe(url)
        assertTrue(result is Outcome.Ok)
        assertEquals(2, runner.calls.size)
        assertTrue("--no-js-runtimes" in runner.calls[0].args)
        assertFalse("--no-js-runtimes" in runner.calls[1].args)
        assertNotNull(cache.get(url, AuthContext.None))
    }

    @Test fun probeFallsBackToJsWhenFastPathHasNoFormats(@TempDir dir: File) = runTest {
        val zooJson = fixture("zoo.json")
        var n = 0
        val runner = FakeRunner { _, _ ->
            if (n++ == 0) RunResult(0, """{"id":"jNQXAC9IVRw","title":"Me at the zoo","formats":[]}""", "")
            else RunResult(0, zooJson, "")
        }
        val cache = ProbeInfoCache(File(dir, "cache"))
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, cache, ioDispatcher = d, parseDispatcher = d)

        val result = engine.probe(url) as Outcome.Ok
        assertTrue(result.value.video.isNotEmpty())
        assertEquals(2, runner.calls.size)
        assertFalse("--no-js-runtimes" in runner.calls[1].args)
    }

    @Test fun probeDoesNotRetryDeterministicErrors(@TempDir dir: File) = runTest {
        val runner = FakeRunner { _, _ -> RunResult(1, "", "ERROR: Private video. Sign in if you've been granted access") }
        val cache = ProbeInfoCache(File(dir, "cache"))
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, cache, ioDispatcher = d, parseDispatcher = d)

        val result = engine.probe(url) as Outcome.Err
        assertEquals(FailureKind.LOGIN_REQUIRED, result.failure.kind)
        assertEquals(1, runner.calls.size)
        assertNull(cache.get(url, AuthContext.None))
    }

    @Test fun probeCancellationKillsSubprocess(@TempDir dir: File) = runTest {
        val started = CompletableDeferred<Unit>()
        val blocker = CompletableDeferred<RunResult>()
        val runner = FakeRunner { _, _ ->
            started.complete(Unit)
            blocker.await()
        }
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, ProbeInfoCache(File(dir, "cache")), ioDispatcher = d, parseDispatcher = d)

        val job = launch { engine.probe(url) }
        started.await()
        job.cancel()
        job.join()

        assertEquals(1, runner.cancelled.size)
        assertEquals(runner.calls.single().processId, runner.cancelled.single())
    }

    @Test fun downloadUsesCachedInfoJson(@TempDir dir: File) = runTest {
        val cache = ProbeInfoCache(File(dir, "cache"))
        cache.put(url, AuthContext.None, fixture("zoo.json"))
        val workDir = File(dir, "work").apply { mkdirs() }
        val outFile = File(workDir, "jNQXAC9IVRw.opus").apply { writeText("ok") }
        val runner = FakeRunner { _, _ -> RunResult(0, outFile.absolutePath + "\n", "") }
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, cache, ioDispatcher = d, parseDispatcher = d)

        val events = engine.download(DownloadRequest(url, FormatChoice.Audio(AudioPreset.BEST_OPUS)), workDir).toList()
        assertEquals(1, runner.calls.size)
        assertTrue("--load-info-json" in runner.calls.single().args)
        assertTrue(runner.calls.single().needsFfmpeg)
        assertTrue(runner.calls.single().hasOnLine)
        assertTrue(events.last() is EngineEvent.Finished)
    }

    @Test fun downloadInvalidatesCacheAndFallsBackToUrlOnFailure(@TempDir dir: File) = runTest {
        val cache = ProbeInfoCache(File(dir, "cache"))
        cache.put(url, AuthContext.None, fixture("zoo.json"))
        val workDir = File(dir, "work").apply { mkdirs() }
        val outFile = File(workDir, "jNQXAC9IVRw.opus").apply { writeText("ok") }
        var n = 0
        val runner = FakeRunner { _, _ ->
            if (n++ == 0) RunResult(1, "", "ERROR: HTTP Error 403: Forbidden")
            else RunResult(0, outFile.absolutePath + "\n", "")
        }
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, cache, ioDispatcher = d, parseDispatcher = d)

        val events = engine.download(DownloadRequest(url, FormatChoice.Audio(AudioPreset.BEST_OPUS)), workDir).toList()
        assertEquals(2, runner.calls.size)
        assertTrue("--load-info-json" in runner.calls[0].args)
        assertFalse("--load-info-json" in runner.calls[1].args)
        assertTrue(url.value in runner.calls[1].args)
        assertNull(cache.get(url, AuthContext.None))
        assertTrue(events.last() is EngineEvent.Finished)
    }

    @Test fun downloadCancellationDoesNotFallback(@TempDir dir: File) = runTest {
        val cache = ProbeInfoCache(File(dir, "cache"))
        cache.put(url, AuthContext.None, fixture("zoo.json"))
        val workDir = File(dir, "work").apply { mkdirs() }
        val runner = FakeRunner { _, _ -> throw CancellationException("cancelled") }
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, cache, ioDispatcher = d, parseDispatcher = d)

        var caught = false
        try {
            engine.download(DownloadRequest(url, FormatChoice.Audio(AudioPreset.BEST_OPUS)), workDir).toList()
        } catch (_: CancellationException) {
            caught = true
        }
        assertTrue(caught)
        assertEquals(1, runner.calls.size)
    }
}
