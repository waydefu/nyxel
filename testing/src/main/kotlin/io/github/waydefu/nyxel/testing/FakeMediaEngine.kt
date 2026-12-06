package io.github.waydefu.nyxel.testing

import io.github.waydefu.nyxel.core.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File

/**
 * Scripted engine. [download] emits [script] in order; with [blockAt] set it suspends before emitting that index until
 * [release] is called, so a test can cancel or inspect mid-download. [stopped] counts collections that ended
 * (finished, failed or cancelled), the stand-in for "the process was stopped".
 */
class FakeMediaEngine(
    var probeResult: Outcome<MediaInfo> = Outcome.Err(Failure(FailureKind.UNKNOWN, "unscripted", false)),
    var script: List<EngineEvent> = emptyList(),
    var blockAt: Int? = null,
) : MediaEngine {
    private val gate = CompletableDeferred<Unit>()
    val downloads = mutableListOf<Pair<DownloadRequest, File>>()
    @Volatile var stopped = 0
        private set
    @Volatile var reachedBlock = false
        private set

    fun release() { gate.complete(Unit) }

    override suspend fun probe(url: SourceUrl, auth: AuthContext) = probeResult

    override fun download(request: DownloadRequest, workDir: File): Flow<EngineEvent> = flow {
        downloads += request to workDir
        try {
            script.forEachIndexed { i, e ->
                if (i == blockAt) { reachedBlock = true; gate.await() }
                emit(e)
            }
        } finally {
            stopped++
        }
    }

    override suspend fun version(): Outcome<String> = Outcome.Ok("fake")
    override suspend fun update(): Outcome<EngineUpdate> = Outcome.Ok(EngineUpdate("fake", "fake", false))
}
