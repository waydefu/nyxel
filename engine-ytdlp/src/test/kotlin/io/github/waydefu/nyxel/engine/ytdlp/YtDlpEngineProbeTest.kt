package io.github.waydefu.nyxel.engine.ytdlp

import io.github.waydefu.nyxel.core.AuthContext
import io.github.waydefu.nyxel.core.Outcome
import io.github.waydefu.nyxel.core.SourceUrl
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class YtDlpEngineProbeTest {
    @TempDir lateinit var dir: File
    private val url = SourceUrl.parse("https://youtu.be/abc")!!
    private val video = """{"id":"abc","title":"t","formats":[{"vcodec":"avc1","acodec":"none","height":480,"ext":"mp4"}]}"""

    private class Runner(var result: RunResult) : CommandRunner {
        val runs = mutableListOf<List<String>>()
        override suspend fun warmUp() = Unit
        override suspend fun version() = "1"
        override suspend fun update(current: String?) = false
        override suspend fun run(args: List<String>, processId: String?, needsFfmpeg: Boolean, onLine: ((String) -> Unit)?): RunResult {
            runs += args
            return result
        }
        override fun cancel(processId: String) = Unit
    }

    @Test fun `a quick list can be downloaded from`() = runBlocking {
        val cache = ProbeInfoCache(dir)
        val info = YtDlpEngine(Runner(RunResult(0, video, "")), cache).probeQuick(url) as Outcome.Ok
        assertEquals(480, info.value.video.single().height)
        assertEquals(video, assertNotNullFile(cache).readText())
    }

    @Test fun `a quick list without formats is none at all`() = runBlocking {
        val cache = ProbeInfoCache(dir)
        assertNull(YtDlpEngine(Runner(RunResult(0, """{"id":"abc","title":"t"}""", "")), cache).probeQuick(url))
        assertNull(cache.get(url, AuthContext.None))
    }

    @Test fun `a quick failure is reported and leaves nothing behind`() = runBlocking {
        val cache = ProbeInfoCache(dir)
        assertTrue(YtDlpEngine(Runner(RunResult(1, "", "ERROR: x")), cache).probeQuick(url) is Outcome.Err)
        assertNull(cache.get(url, AuthContext.None))
    }

    @Test fun `other sites are not read twice`() = runBlocking {
        val runner = Runner(RunResult(0, video, ""))
        assertNull(YtDlpEngine(runner, ProbeInfoCache(dir)).probeQuick(SourceUrl.parse("https://vimeo.com/1")!!))
        assertEquals(emptyList<List<String>>(), runner.runs)
    }

    private fun assertNotNullFile(cache: ProbeInfoCache): File = cache.get(url, AuthContext.None).also { assertNotNull(it) }!!
}
