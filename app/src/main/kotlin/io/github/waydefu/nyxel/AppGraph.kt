package io.github.waydefu.nyxel

import android.content.Context
import io.github.waydefu.nyxel.core.MediaEngine
import io.github.waydefu.nyxel.engine.ytdlp.YtDlpEngine

/** The only assembly point: every implementation is chosen here (docs/ARCHITECTURE.md §1, no DI framework). */
class AppGraph(context: Context) {
    val engine: MediaEngine by lazy { YtDlpEngine(context.applicationContext) }
}
