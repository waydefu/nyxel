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
import kotlin.coroutines.cancellation.CancellationException

internal class RunResult(val exitCode: Int, val out: String, val err: String)

/** The single place that calls youtubedl-android. Nothing from the library leaves this file. */
internal class YtDlpRunner(context: Context) {
    private val app = context.applicationContext
    private val initLock = Mutex()
    @Volatile private var ready = false

    /** First call unpacks the bundled Python/ffmpeg (seconds), so it runs on IO and only once. */
    private suspend fun ensureInit() {
        if (ready) return
        initLock.withLock {
            if (ready) return
            withContext(Dispatchers.IO) {
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
            }
            ready = true
        }
    }

    suspend fun version(): String = withContext(Dispatchers.IO) {
        ensureInit()
        YoutubeDL.getInstance().execute(YoutubeDLRequest(emptyList()).addOption("--version")).out.trim()
    }

    /** @return true when a new binary was installed, false when already up to date. */
    suspend fun updateStable(): Boolean = withContext(Dispatchers.IO) {
        ensureInit()
        YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE) == YoutubeDL.UpdateStatus.DONE
    }

    /**
     * Runs yt-dlp with [args] (URL included). A failing yt-dlp comes back as a [RunResult] with exitCode != 0 and its
     * stderr, not as an exception: the library throws YoutubeDLException(stderr) on exit > 0 and keeps no exit code.
     * Throws [CancellationException] when [cancel] killed the process. [onLine] runs on the reader thread for every stdout line.
     */
    suspend fun run(args: List<String>, processId: String? = null, onLine: (String) -> Unit = {}): RunResult =
        withContext(Dispatchers.IO) {
            ensureInit()
            try {
                val r = YoutubeDL.getInstance().execute(YoutubeDLRequest(emptyList()).addCommands(args), processId) { _, _, line -> onLine(line) }
                RunResult(r.exitCode, r.out, r.err)
            } catch (e: YoutubeDL.CanceledException) {
                throw CancellationException("yt-dlp process cancelled")
            } catch (e: YoutubeDLException) {
                RunResult(1, "", e.message.orEmpty())
            }
        }

    /** Kills the process started with [processId]; the blocked [run] then throws [CancellationException]. */
    fun cancel(processId: String) {
        YoutubeDL.getInstance().destroyProcessById(processId)
    }
}
