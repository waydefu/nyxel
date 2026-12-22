package io.github.waydefu.nyxel

import android.app.Application
import androidx.work.Configuration
import androidx.work.WorkManager
import io.github.waydefu.nyxel.core.AppLog
import io.github.waydefu.nyxel.core.DownloadController
import io.github.waydefu.nyxel.core.DownloadStore
import io.github.waydefu.nyxel.core.MediaEngine
import io.github.waydefu.nyxel.core.MediaLibrary
import io.github.waydefu.nyxel.core.SettingsStore
import io.github.waydefu.nyxel.core.Thumbnails
import io.github.waydefu.nyxel.download.EngineUpdates
import io.github.waydefu.nyxel.feature.library.LibraryDependencies
import io.github.waydefu.nyxel.feature.settings.SettingsDependencies
import io.github.waydefu.nyxel.feature.share.ShareDependencies
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NyxelApp : Application(), Configuration.Provider, ShareDependencies, LibraryDependencies, SettingsDependencies {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val graph by lazy { AppGraph(this, scope) }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(graph.workerFactory).build()

    override val engine: MediaEngine get() = graph.engine
    override val settings: SettingsStore get() = graph.settings
    override val store: DownloadStore get() = graph.store
    override val controller: DownloadController get() = graph.controller
    override val library: MediaLibrary get() = graph.library
    override val log: AppLog get() = graph.log
    override val thumbnails: Thumbnails get() = graph.thumbnails

    override fun onCreate() {
        super.onCreate()
        // A process death mid-download leaves Running rows with no work behind them: requeue and restart the queue.
        scope.launch {
            runCatching { graph.reconciler.reconcile() }.onFailure { graph.log.error("NyxelApp", "reconcile failed", it) }
        }
        scope.launch {
            runCatching { graph.warmUpEngine() }.onFailure { graph.log.error("NyxelApp", "engine warm-up failed", it) }
        }
        runCatching { EngineUpdates.schedule(WorkManager.getInstance(this)) }
            .onFailure { graph.log.error("NyxelApp", "weekly engine update not scheduled", it) }
    }
}
