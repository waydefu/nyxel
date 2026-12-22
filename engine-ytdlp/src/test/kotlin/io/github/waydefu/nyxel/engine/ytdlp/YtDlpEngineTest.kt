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
        override suspend fun update(current: String?): Boolean = false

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

    @Test fun probeUsesFullFormatsCachesJsonAndSkipsFfmpegAndCallback(@TempDir dir: File) = runTest {
        val bbbJson = fixture("bigbuckbunny.json")
        val runner = FakeRunner { _, _ -> RunResult(0, bbbJson, "") }
        val cache = ProbeInfoCache(File(dir, "cache"))
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, cache, ioDispatcher = d, parseDispatcher = d)

        val result = engine.probe(url)
        assertTrue(result is Outcome.Ok)
        assertEquals(1, runner.calls.size)
        val call = runner.calls.single()
        assertFalse("--no-js-runtimes" in call.args)
        assertFalse(call.needsFfmpeg)
        assertFalse(call.hasOnLine)
        assertNotNull(call.processId)
        assertTrue(runner.cancelled.isEmpty())
        assertNotNull(cache.get(url, AuthContext.None))
    }

    @Test fun probeErrorDoesNotCacheAndReturnsMappedFailure(@TempDir dir: File) = runTest {
        val runner = FakeRunner { _, _ -> RunResult(1, "", "ERROR: Private video. Sign in if you've been granted access") }
        val cache = ProbeInfoCache(File(dir, "cache"))
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, cache, ioDispatcher = d, parseDispatcher = d)

        val result = engine.probe(url) as Outcome.Err
        assertEquals("LOGIN_REQUIRED", result.failure.kind.name)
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

    @Test fun downloadInvalidatesCacheAndFallsBackToUrlWhenUpstreamDidNotRetry(@TempDir dir: File) = runTest {
        val cache = ProbeInfoCache(File(dir, "cache"))
        cache.put(url, AuthContext.None, fixture("zoo.json"))
        val workDir = File(dir, "work").apply { mkdirs() }
        val existing = File(workDir, "keep.part").apply { writeText("keep") }
        val stalePart = File(workDir, "stale.mp3.part")
        val outFile = File(workDir, "jNQXAC9IVRw.opus").apply { writeText("ok") }
        var n = 0
        val runner = FakeRunner { _, _ ->
            if (n++ == 0) {
                stalePart.writeText("partial")
                RunResult(1, "", "ERROR: fragment 2 not found, unable to continue")
            } else {
                RunResult(0, outFile.absolutePath + "\n", "")
            }
        }
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, cache, ioDispatcher = d, parseDispatcher = d)

        val events = engine.download(DownloadRequest(url, FormatChoice.Audio(AudioPreset.BEST_OPUS)), workDir).toList()
        assertEquals(2, runner.calls.size)
        assertTrue("--abort-on-unavailable-fragments" in runner.calls[0].args)
        assertTrue("--load-info-json" in runner.calls[0].args)
        assertFalse("--load-info-json" in runner.calls[1].args)
        assertTrue("--abort-on-unavailable-fragments" in runner.calls[1].args)
        assertTrue(url.value in runner.calls[1].args)
        assertNull(cache.get(url, AuthContext.None))
        assertFalse(stalePart.exists())
        assertTrue(existing.exists())
        assertTrue(events.last() is EngineEvent.Finished)
    }

    @Test fun downloadFallsBackAndDeletesTruncatedOutputWhenFragmentSkipped(@TempDir dir: File) = runTest {
        val cache = ProbeInfoCache(File(dir, "cache"))
        cache.put(url, AuthContext.None, fixture("zoo.json"))
        val workDir = File(dir, "work").apply { mkdirs() }
        val truncated = File(workDir, "clip.mp3")
        val complete = File(workDir, "complete.mp3")
        var n = 0
        val runner = FakeRunner { _, _ ->
            if (n++ == 0) {
                truncated.writeText("short")
                RunResult(0, "[download] Skipping fragment 2 ...\n${truncated.absolutePath}\n", "")
            } else {
                complete.writeText("full")
                RunResult(0, "${complete.absolutePath}\n", "")
            }
        }
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, cache, ioDispatcher = d, parseDispatcher = d)

        val events = engine.download(DownloadRequest(url, FormatChoice.Audio(AudioPreset.MP3_128)), workDir).toList()
        assertEquals(2, runner.calls.size)
        assertNull(cache.get(url, AuthContext.None))
        assertFalse(truncated.exists())
        val finished = events.last() as EngineEvent.Finished
        assertEquals(listOf(complete), finished.files)
    }

    @Test fun downloadDoesNotRepeatUrlWhenUpstreamAlreadyRetried(@TempDir dir: File) = runTest {
        val cache = ProbeInfoCache(File(dir, "cache"))
        cache.put(url, AuthContext.None, fixture("zoo.json"))
        val workDir = File(dir, "work").apply { mkdirs() }
        val runner = FakeRunner { _, _ ->
            RunResult(
                1,
                "",
                "WARNING: The info failed to download: HTTP Error 403; trying with URL https://www.youtube.com/watch?v=jNQXAC9IVRw\nERROR: HTTP Error 403: Forbidden",
            )
        }
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, cache, ioDispatcher = d, parseDispatcher = d)

        val events = engine.download(DownloadRequest(url, FormatChoice.Audio(AudioPreset.BEST_OPUS)), workDir).toList()
        assertEquals(1, runner.calls.size)
        assertNull(cache.get(url, AuthContext.None))
        assertTrue(events.last() is EngineEvent.Failed)
    }

    @Test fun warmUpPrunesExpiredCacheAndCallsRunner(@TempDir dir: File) = runTest {
        var now = 1_000L
        val cache = ProbeInfoCache(File(dir, "cache"), clock = { now }, ttlMs = 5_000L)
        cache.put(url, AuthContext.None, fixture("zoo.json"))
        val cachedFile = cache.get(url, AuthContext.None)!!
        now = 6_001L
        val runner = FakeRunner { _, _ -> RunResult(0, "", "") }
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, cache, ioDispatcher = d, parseDispatcher = d)

        engine.warmUp()
        assertFalse(cachedFile.exists())
        assertEquals(1, runner.warmedUp)
    }

    @Test fun downloadFallsBackWhenSkippedFragmentOnlyInStderr(@TempDir dir: File) = runTest {
        val cache = ProbeInfoCache(File(dir, "cache"))
        cache.put(url, AuthContext.None, fixture("zoo.json"))
        val workDir = File(dir, "work").apply { mkdirs() }
        val truncated = File(workDir, "clip.mp3")
        val complete = File(workDir, "complete.mp3")
        var n = 0
        val runner = FakeRunner { _, _ ->
            if (n++ == 0) {
                truncated.writeText("short")
                RunResult(0, "${truncated.absolutePath}\n", "[download] Skipping fragment 3 ...")
            } else {
                complete.writeText("full")
                RunResult(0, "${complete.absolutePath}\n", "")
            }
        }
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, cache, ioDispatcher = d, parseDispatcher = d)

        val events = engine.download(DownloadRequest(url, FormatChoice.Audio(AudioPreset.MP3_128)), workDir).toList()
        assertEquals(2, runner.calls.size)
        assertNull(cache.get(url, AuthContext.None))
        assertFalse(truncated.exists())
        assertEquals(listOf(complete), (events.last() as EngineEvent.Finished).files)
    }

    /** Without a cached probe there is no fallback, so a truncated file must fail, and be gone when the user retries. */
    @Test fun truncatedLiveDownloadFails(@TempDir dir: File) = runTest {
        val workDir = File(dir, "work").apply { mkdirs() }
        val truncated = File(workDir, "clip.mp4")
        val runner = FakeRunner { _, _ ->
            truncated.writeText("short")
            RunResult(0, "[download] fragment not found; Skipping fragment 6 ...\n${truncated.absolutePath}\n", "")
        }
        val d = StandardTestDispatcher(testScheduler)
        val engine = YtDlpEngine(runner, ProbeInfoCache(File(dir, "cache")), ioDispatcher = d, parseDispatcher = d)

        val end = engine.download(DownloadRequest(url, FormatChoice.Video(720, 30, false)), workDir).toList().last()
        assertEquals(FailureKind.NETWORK, (end as EngineEvent.Failed).failure.kind)
        assertTrue(end.failure.retryable)
        assertFalse(truncated.exists())
    }

    @Test fun downloadCancellationDoesNotFallback(@TempDir dir: File) = runTest {
        val cache = ProbeInfoCache(File(dir, "cache"))
        cache.put(url, AuthContext.None, fixture("zoo.json"))
        val workDir = File(dir, "work").apply { mkdirs() }
        val part = File(workDir, "partial.mp3.part").apply { writeText("partial") }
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
        assertNotNull(cache.get(url, AuthContext.None))
        assertTrue(part.exists())
    }
}
