package io.github.waydefu.nyxel.engine.ytdlp

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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
}
