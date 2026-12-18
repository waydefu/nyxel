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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException

class YtDlpEngine internal constructor(
    private val runner: CommandRunner,
    private val infoCache: ProbeInfoCache,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val parseDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : MediaEngine {
    constructor(context: Context) : this(
        runner = YtDlpRunner(context),
        infoCache = ProbeInfoCache(File(context.applicationContext.cacheDir, "probe-info")),
    )

    // The weekly worker and the settings button may update at the same time; the library rewrites one directory.
    private val updateLock = Mutex()

    /** Pre-warms Python/yt-dlp extraction in the background so the first share probe does not wait for it. */
    suspend fun warmUp() {
        runner.warmUp()
    }

    override suspend fun probe(url: SourceUrl, auth: AuthContext): Outcome<MediaInfo> = try {
        // Fast path: skip QuickJS first (~3-4 s vs ~15-20 s on YouTube), falling back only when JS may be required.
        val fast = runProbe(url, auth, useJsRuntime = false)
        when (val o = fast.outcome) {
            is Outcome.Ok -> {
                if (o.value.hasFormats()) {
                    withContext(ioDispatcher) { infoCache.put(url, auth, fast.rawJson) }
                    o
                } else {
                    val full = runProbe(url, auth, useJsRuntime = true)
                    if (full.outcome is Outcome.Ok) {
                        if (full.outcome.value.hasFormats()) {
                            withContext(ioDispatcher) { infoCache.put(url, auth, full.rawJson) }
                        }
                        full.outcome
                    } else {
                        o
                    }
                }
            }
            is Outcome.Err -> {
                if (o.failure.kind !in JS_FALLBACK_FAILURES) {
                    o
                } else {
                    val full = runProbe(url, auth, useJsRuntime = true)
                    if (full.outcome is Outcome.Ok && full.outcome.value.hasFormats()) {
                        withContext(ioDispatcher) { infoCache.put(url, auth, full.rawJson) }
                    }
                    full.outcome
                }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Outcome.Err(classify(e))
    }

    override fun download(request: DownloadRequest, workDir: File): Flow<EngineEvent> = channelFlow {
        workDir.mkdirs()
        val cachedInfo = withContext(ioDispatcher) { infoCache.get(request.url, request.auth) }
        val onProgress: (String) -> Unit = { line ->
            // Progress is lossy: drop it rather than block the reader thread (and yt-dlp) on a slow collector.
            YtDlpProgress.parse(line)?.let { trySend(it) }
        }
        if (cachedInfo != null) {
            val cachedOutcome = runDownloadAttempt(request, workDir, cachedInfo, onProgress)
            if (cachedOutcome is EngineEvent.Finished) {
                send(cachedOutcome)
                return@channelFlow
            }
            // Cached info JSON may be stale or incompatible with the chosen format; invalidate and retry from URL.
            withContext(ioDispatcher) { infoCache.invalidate(request.url, request.auth) }
        }
        send(runDownloadAttempt(request, workDir, infoJson = null, onProgress = onProgress))
    }

    override suspend fun version(): Outcome<String> = guard { runner.version() }

    override suspend fun update(): Outcome<EngineUpdate> = updateLock.withLock {
        guard {
            val from = runCatching { runner.version() }.getOrNull()
            val changed = runner.updateStable()
            EngineUpdate(from = from, to = runner.version(), changed = changed)
        }
    }

    private data class ProbeAttempt(val outcome: Outcome<MediaInfo>, val rawJson: String)

    private suspend fun runProbe(url: SourceUrl, auth: AuthContext, useJsRuntime: Boolean): ProbeAttempt {
        val r = runCancellable("nyxel-probe-") { pid ->
            runner.run(YtDlpArgs.probeArgs(url, auth, useJsRuntime), processId = pid, needsFfmpeg = false, onLine = null)
        }
        if (r.exitCode != 0) return ProbeAttempt(Outcome.Err(YtDlpErrorMapper.map(r.exitCode, r.err)), "")
        val parsed = withContext(parseDispatcher) { YtDlpInfoParser.parse(r.out) }
        return ProbeAttempt(parsed, r.out)
    }

    private suspend fun runDownloadAttempt(
        request: DownloadRequest,
        workDir: File,
        infoJson: File?,
        onProgress: (String) -> Unit,
    ): EngineEvent {
        val result = try {
            runCancellable("nyxel-") { pid ->
                withContext(ioDispatcher) {
                    runner.run(
                        YtDlpArgs.buildArgs(request, workDir, infoJson),
                        processId = pid,
                        needsFfmpeg = true,
                        onLine = onProgress,
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return EngineEvent.Failed(classify(e))
        }
        if (result.exitCode != 0) return EngineEvent.Failed(YtDlpErrorMapper.map(result.exitCode, result.err))
        val files = result.out.lines().map { it.trim() }.filter { it.startsWith("/") }.distinct().map(::File).filter { it.exists() }
        return if (files.isEmpty()) {
            EngineEvent.Failed(Failure(FailureKind.UNKNOWN, "no output file reported", retryable = true))
        } else {
            EngineEvent.Finished(files)
        }
    }

    private suspend fun <T> runCancellable(pidPrefix: String, block: suspend (String) -> T): T = coroutineScope {
        val pid = pidPrefix + UUID.randomUUID()
        val done = AtomicBoolean(false)
        // The library call blocks and ignores coroutine cancellation, so a sibling kills the process when we are cancelled.
        val killer = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                if (done.compareAndSet(false, true)) runner.cancel(pid)
            }
        }
        try {
            block(pid).also { done.set(true) }
        } catch (e: CancellationException) {
            if (done.compareAndSet(false, true)) runner.cancel(pid)
            throw e
        } finally {
            done.set(true)
            killer.cancel()
        }
    }

    private fun MediaInfo.hasFormats(): Boolean = video.isNotEmpty() || audio.isNotEmpty()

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

    private companion object {
        /** Failure kinds where missing a JS runtime may be the cause; deterministic failures return immediately. */
        val JS_FALLBACK_FAILURES = setOf(
            FailureKind.FORMAT_GONE,
            FailureKind.ENGINE_OUTDATED,
            FailureKind.ENGINE_BROKEN,
            FailureKind.UNKNOWN,
        )
    }
}
