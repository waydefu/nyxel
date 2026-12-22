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

    // The weekly worker and the settings button may update at the same time; both replace one file.
    private val updateLock = Mutex()

    /** Pre-warms Python/yt-dlp extraction and sweeps expired probe cache files in the background. */
    suspend fun warmUp() {
        withContext(ioDispatcher) { infoCache.pruneExpired() }
        runner.warmUp()
    }

    override suspend fun probe(url: SourceUrl, auth: AuthContext): Outcome<MediaInfo> =
        read(url, auth, YtDlpArgs.probeArgs(url, auth))

    override suspend fun probeQuick(url: SourceUrl, auth: AuthContext): Outcome<MediaInfo>? {
        val args = YtDlpArgs.quickProbeArgs(url, auth) ?: return null
        // An older yt-dlp, like the one inside the APK, ignores the unknown client and does the full, slow read twice.
        val version = runner.knownVersion() ?: return null
        if (version < YtDlpArgs.QUICK_PROBE_MIN_VERSION) return null
        // Without both kinds it is too short a list to show: the music tiles would come late, and far from their place.
        return read(url, auth, args).takeIf { it !is Outcome.Ok || (it.value.video.isNotEmpty() && it.value.audio.isNotEmpty()) }
    }

    /** Also keeps the JSON, so that the download can start from it; if its links fail, [download] reads the site again. */
    private suspend fun read(url: SourceUrl, auth: AuthContext, args: List<String>): Outcome<MediaInfo> = try {
        val r = runCancellable("nyxel-probe-") { pid ->
            runner.run(args, processId = pid, needsFfmpeg = false, onLine = null)
        }
        if (r.exitCode != 0) {
            Outcome.Err(YtDlpErrorMapper.map(r.exitCode, r.err))
        } else {
            val parsed = withContext(parseDispatcher) { YtDlpInfoParser.parse(r.out) }
            if (parsed is Outcome.Ok && parsed.value.hasFormats()) {
                withContext(ioDispatcher) { infoCache.put(url, auth, r.out) }
            }
            parsed
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Outcome.Err(classify(e))
    }

    override fun download(request: DownloadRequest, workDir: File): Flow<EngineEvent> = channelFlow {
        withContext(ioDispatcher) { workDir.mkdirs() }
        val cachedInfo = withContext(ioDispatcher) { infoCache.get(request.url, request.auth) }
        // Progress is lossy: drop it rather than block the reader thread (and yt-dlp) on a slow collector.
        // One tracker per attempt: a fallback starts over from zero.
        fun onProgress(): (String) -> Unit {
            val tracker = YtDlpProgressTracker()
            return { line -> tracker.parse(line)?.let { trySend(it) } }
        }
        if (cachedInfo != null) {
            val existingNames = withContext(ioDispatcher) { workDir.list()?.toSet().orEmpty() }
            val cachedAttempt = runDownloadAttempt(request, workDir, cachedInfo, onProgress())
            if (cachedAttempt.event is EngineEvent.Finished) {
                send(cachedAttempt.event)
                return@channelFlow
            }
            // Cached info JSON may be stale or incompatible with the chosen format; always invalidate it.
            withContext(ioDispatcher) { infoCache.invalidate(request.url, request.auth) }
            if (cachedAttempt.upstreamRetriedUrl) {
                send(cachedAttempt.event)
                return@channelFlow
            }
            // Drop any new partial/truncated files created by the stale cache before retrying from the live URL.
            withContext(ioDispatcher) {
                workDir.listFiles().orEmpty()
                    .filter { it.name !in existingNames }
                    .forEach { it.deleteRecursively() }
            }
        }
        send(runDownloadAttempt(request, workDir, infoJson = null, onProgress = onProgress()).event)
    }

    override suspend fun version(): Outcome<String> = guard { runner.version() }

    override suspend fun update(): Outcome<EngineUpdate> = updateLock.withLock {
        guard {
            val from = runCatching { runner.version() }.getOrNull()
            val changed = runner.update(from)
            EngineUpdate(from = from, to = runner.version(), changed = changed)
        }
    }

    private data class DownloadAttempt(val event: EngineEvent, val upstreamRetriedUrl: Boolean = false)

    private suspend fun runDownloadAttempt(
        request: DownloadRequest,
        workDir: File,
        infoJson: File?,
        onProgress: (String) -> Unit,
    ): DownloadAttempt {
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
            return DownloadAttempt(EngineEvent.Failed(classify(e)))
        }
        if (result.exitCode != 0) {
            val retried = infoJson != null && UPSTREAM_URL_RETRY_MARKER in result.err
            return DownloadAttempt(EngineEvent.Failed(YtDlpErrorMapper.map(result.exitCode, result.err)), retried)
        }
        val files = result.out.lines().map { it.trim() }.filter { it.startsWith("/") }.distinct().map(::File).filter { it.exists() }
        // Defence in depth alongside --abort-on-unavailable-fragments: never publish a truncated download. The output goes
        // too, or a retry would find it "already downloaded" and publish it after all.
        if (SKIPPED_FRAGMENT_MARKER in result.out || SKIPPED_FRAGMENT_MARKER in result.err) {
            withContext(ioDispatcher) { files.filter { it.startsWith(workDir) }.forEach { it.delete() } }
            return DownloadAttempt(EngineEvent.Failed(Failure(FailureKind.NETWORK, "download skipped fragments", retryable = true)))
        }
        val event = if (files.isEmpty()) {
            EngineEvent.Failed(Failure(FailureKind.UNKNOWN, "no output file reported", retryable = true))
        } else {
            EngineEvent.Finished(files)
        }
        return DownloadAttempt(event)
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
        // yt-dlp YoutubeDL.py logs this warning when --load-info-json fails and it retries the webpage URL itself.
        const val UPSTREAM_URL_RETRY_MARKER = "trying with URL"
        const val SKIPPED_FRAGMENT_MARKER = "Skipping fragment"
    }
}
