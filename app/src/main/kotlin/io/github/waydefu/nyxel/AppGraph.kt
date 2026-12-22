package io.github.waydefu.nyxel

import android.content.Context
import androidx.work.DelegatingWorkerFactory
import androidx.work.WorkManager
import io.github.waydefu.nyxel.core.AppLog
import io.github.waydefu.nyxel.core.DownloadStore
import io.github.waydefu.nyxel.core.MediaEngine
import io.github.waydefu.nyxel.core.MediaLibrary
import io.github.waydefu.nyxel.core.SettingsStore
import io.github.waydefu.nyxel.core.Thumbnails
import io.github.waydefu.nyxel.data.DeviceThumbnails
import io.github.waydefu.nyxel.data.FileAppLog
import io.github.waydefu.nyxel.data.MediaStoreLibrary
import io.github.waydefu.nyxel.data.PrefsSettingsStore
import io.github.waydefu.nyxel.data.RoomDownloadStore
import io.github.waydefu.nyxel.download.DownloadNotifications
import io.github.waydefu.nyxel.download.DownloadReconciler
import io.github.waydefu.nyxel.download.DownloadRunner
import io.github.waydefu.nyxel.download.DownloadWorkerFactory
import io.github.waydefu.nyxel.download.EngineUpdateWorkerFactory
import io.github.waydefu.nyxel.download.WorkDirs
import io.github.waydefu.nyxel.download.WorkManagerDownloadController
import io.github.waydefu.nyxel.download.activeDownloadWorkNames
import io.github.waydefu.nyxel.download.makeRoomFor
import io.github.waydefu.nyxel.engine.ytdlp.YtDlpEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File

/** The only assembly point: every implementation is chosen here (docs/ARCHITECTURE.md §1, no DI framework). */
class AppGraph(context: Context, private val scope: CoroutineScope) {
    private val app = context.applicationContext
    private val clock: () -> Long = System::currentTimeMillis

    private val ytDlpEngine by lazy { YtDlpEngine(app) }
    val engine: MediaEngine get() = ytDlpEngine
    suspend fun warmUpEngine() = ytDlpEngine.warmUp()
    val store: DownloadStore by lazy { RoomDownloadStore(app) }
    val settings: SettingsStore by lazy { PrefsSettingsStore(app) }
    val library: MediaLibrary by lazy { MediaStoreLibrary(app) }
    val log: AppLog by lazy { FileAppLog(app) }
    val thumbnails: Thumbnails by lazy { DeviceThumbnails(app, log) }
    private val notifications by lazy { DownloadNotifications(app) { id -> scope.launch { controller.cancel(id) } } }

    // WorkManager asks NyxelApp for its Configuration on first use, which reads workerFactory below.
    val controller by lazy { WorkManagerDownloadController(store, WorkManager.getInstance(app), workDirs, clock) }

    /** Partial downloads live in no-backup storage so a retry resumes and a cache clear does not lose them. */
    private val workDirs by lazy { WorkDirs(File(app.noBackupFilesDir, "work")) }
    private val runner by lazy { DownloadRunner(engine, store, library, log, workDirs, clock, app::makeRoomFor) }

    // `{ controller.pump() }`, not `controller::pump`: a bound reference reads `controller` now, and creating it calls
    // WorkManager.getInstance, which asks NyxelApp for this factory again (init cycle, StackOverflowError on device).
    val workerFactory by lazy {
        DelegatingWorkerFactory().apply {
            addFactory(DownloadWorkerFactory({ runner }, store, notifications) { controller.pump() })
            addFactory(EngineUpdateWorkerFactory({ engine }, log))
        }
    }

    val reconciler by lazy {
        DownloadReconciler(store, workDirs, { WorkManager.getInstance(app).activeDownloadWorkNames() }) { controller.pump() }
    }
}
