package io.github.waydefu.nyxel.engine.ytdlp

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

internal class RunResult(val exitCode: Int, val out: String, val err: String)

internal interface CommandRunner {
    suspend fun warmUp()
    suspend fun version(): String

    /** [version] as far as it is known without running yt-dlp. */
    suspend fun knownVersion(): String? = null
    suspend fun update(current: String?): Boolean
    suspend fun run(
        args: List<String>,
        processId: String? = null,
        needsFfmpeg: Boolean = false,
        onLine: ((String) -> Unit)? = null,
    ): RunResult
    fun cancel(processId: String)
}

/** The single place that calls youtubedl-android. Nothing from the library leaves this file. */
internal class YtDlpRunner(context: Context) : CommandRunner {
    private val app = context.applicationContext
    private val cacheDir = File(app.cacheDir, "yt-dlp")
    // Where the library unpacks its bundled yt-dlp and runs it from (YoutubeDL.init_ytdlp in 0.18.1).
    private val binary = File(app.noBackupFilesDir, "youtubedl-android/yt-dlp/yt-dlp")
    private val updater = YtDlpUpdater(binary)
    private val versionNote = YtDlpVersionNote(binary, File(app.noBackupFilesDir, "yt-dlp-version"))
    private val pluginDir = File(app.noBackupFilesDir, "yt-dlp-plugins")
    private val ytDlpInitLock = Mutex()
    private val ffmpegInitLock = Mutex()
    @Volatile private var ytDlpReady = false
    @Volatile private var ffmpegReady = false

    /** First call unpacks bundled Python/yt-dlp (seconds), so it runs on IO and only once. */
    private suspend fun ensureYtDlpInit() {
        if (ytDlpReady) return
        ytDlpInitLock.withLock {
            if (ytDlpReady) return
            withContext(Dispatchers.IO) {
                YoutubeDL.getInstance().init(app)
                YtDlpPlayerCache.ensurePlugin(pluginDir)
            }
            ytDlpReady = true
        }
    }

    /** FFmpeg is only needed for downloads/remuxing; keep its 35 MB first-run extraction off the probe path. */
    private suspend fun ensureFfmpegInit() {
        if (ffmpegReady) return
        ffmpegInitLock.withLock {
            if (ffmpegReady) return
            withContext(Dispatchers.IO) { FFmpeg.getInstance().init(app) }
            ffmpegReady = true
        }
    }

    override suspend fun warmUp() {
        ensureYtDlpInit()
        withContext(Dispatchers.IO) { YtDlpPlayerCache.pruneScripts(app.cacheDir) }
        if (knownVersion() == null) version()
    }

    override suspend fun version(): String = withContext(Dispatchers.IO) {
        ensureYtDlpInit()
        versionNote.refresh { YoutubeDL.getInstance().execute(YoutubeDLRequest(emptyList()).addOption("--version")).out.trim() }
    }

    override suspend fun knownVersion(): String? = withContext(Dispatchers.IO) { versionNote.read() }

    /** @return true when a new binary was installed, false when [current] is the released version. */
    override suspend fun update(current: String?): Boolean = withContext(Dispatchers.IO) {
        ensureYtDlpInit()
        updater.update(current, ::version)
    }

    /**
     * Runs yt-dlp with [args] (URL or `--load-info-json` included). A failing yt-dlp comes back as a [RunResult] with
     * exitCode != 0 and its stderr, not as an exception: the library throws YoutubeDLException(stderr) on exit > 0 and
     * keeps no exit code. Throws [CancellationException] when [cancel] killed the process. When [onLine] is null, no
     * progress callback is attached so large single-line JSON output skips per-line regex matching in the library.
     */
    override suspend fun run(
        args: List<String>,
        processId: String?,
        needsFfmpeg: Boolean,
        onLine: ((String) -> Unit)?,
    ): RunResult = withContext(Dispatchers.IO) {
        ensureYtDlpInit()
        if (needsFfmpeg) ensureFfmpegInit()
        cacheDir.mkdirs()
        // Explicitly set --cache-dir via addOption so youtubedl-android does not force --no-cache-dir.
        val request = YoutubeDLRequest(emptyList())
            .addOption("--cache-dir", cacheDir.absolutePath)
        if (YtDlpPlayerCache.ensurePlugin(pluginDir)) {
            request.addOption("--plugin-dirs", pluginDir.absolutePath)
        }
        request.addCommands(args)
        try {
            val r = if (onLine == null) {
                YoutubeDL.getInstance().execute(request, processId)
            } else {
                YoutubeDL.getInstance().execute(request, processId) { _, _, line -> onLine(line) }
            }
            RunResult(r.exitCode, r.out, r.err)
        } catch (e: YoutubeDL.CanceledException) {
            throw CancellationException("yt-dlp process cancelled")
        } catch (e: YoutubeDLException) {
            RunResult(1, "", e.message.orEmpty())
        } finally {
            YtDlpPlayerCache.prune(cacheDir)
            YtDlpPlayerCache.pruneScripts(app.cacheDir) // the library makes this folder yt-dlp's TMPDIR
        }
    }

    /** Kills the process started with [processId]; the blocked [run] then throws [CancellationException]. */
    override fun cancel(processId: String) {
        YoutubeDL.getInstance().destroyProcessById(processId)
    }
}
