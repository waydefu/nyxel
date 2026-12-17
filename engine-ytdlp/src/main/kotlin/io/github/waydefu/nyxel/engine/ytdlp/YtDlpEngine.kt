package io.github.waydefu.nyxel.engine.ytdlp

import android.content.Context
import io.github.waydefu.nyxel.core.AuthContext
import io.github.waydefu.nyxel.core.DownloadRequest
import io.github.waydefu.nyxel.core.EngineEvent
import io.github.waydefu.nyxel.core.EngineUpdate
import io.github.waydefu.nyxel.core.Failure
import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.MediaEngine
import io.github.waydefu.nyxel.core.MediaInfo
import io.github.waydefu.nyxel.core.Outcome
import io.github.waydefu.nyxel.core.SourceUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

class YtDlpEngine(context: Context) : MediaEngine {
    private val runner = YtDlpRunner(context)
    // The weekly worker and the settings button may update at the same time; the library rewrites one directory.
    private val updateLock = Mutex()

    override suspend fun probe(url: SourceUrl, auth: AuthContext): Outcome<MediaInfo> = try {
        val r = runner.run(YtDlpArgs.probeArgs(url, auth))
        if (r.exitCode != 0) Outcome.Err(YtDlpErrorMapper.map(r.exitCode, r.err)) else YtDlpInfoParser.parse(r.out)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Outcome.Err(classify(e))
    }

    override fun download(request: DownloadRequest, workDir: File): Flow<EngineEvent> = channelFlow {
        workDir.mkdirs()
        val pid = "nyxel-" + UUID.randomUUID()
        // The library call blocks and ignores coroutine cancellation, so a sibling kills the process when we are cancelled.
        val killer = launch { try { awaitCancellation() } finally { runner.cancel(pid) } }
        val result = try {
            withContext(Dispatchers.IO) {
                runner.run(YtDlpArgs.buildArgs(request, workDir), pid) { line ->
                    // Progress is lossy: drop it rather than block the reader thread (and yt-dlp) on a slow collector.
                    YtDlpProgress.parse(line)?.let { trySend(it) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            killer.cancel()
            send(EngineEvent.Failed(classify(e)))
            return@channelFlow
        }
        killer.cancel()
        if (result.exitCode != 0) {
            send(EngineEvent.Failed(YtDlpErrorMapper.map(result.exitCode, result.err)))
            return@channelFlow
        }
        val files = result.out.lines().map { it.trim() }.filter { it.startsWith("/") }.distinct().map(::File).filter { it.exists() }
        send(if (files.isEmpty()) EngineEvent.Failed(Failure(FailureKind.UNKNOWN, "no output file reported", retryable = true)) else EngineEvent.Finished(files))
    }

    override suspend fun version(): Outcome<String> = guard { runner.version() }

    override suspend fun update(): Outcome<EngineUpdate> = updateLock.withLock {
        guard {
            val from = runCatching { runner.version() }.getOrNull()
            val changed = runner.updateStable()
            EngineUpdate(from = from, to = runner.version(), changed = changed)
        }
    }

    private inline fun <T> guard(block: () -> T): Outcome<T> = try {
        Outcome.Ok(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Outcome.Err(classify(e))
    }

    // shortcut: coarse split for engine self-management only; per-download errors go through YtDlpErrorMapper.
    private fun classify(e: Exception): Failure {
        val network = generateSequence<Throwable>(e) { it.cause }.any { it is IOException }
        return if (network) Failure(FailureKind.NETWORK, e.javaClass.simpleName, retryable = true)
        else Failure(FailureKind.ENGINE_BROKEN, e.javaClass.simpleName, retryable = false)
    }
}
