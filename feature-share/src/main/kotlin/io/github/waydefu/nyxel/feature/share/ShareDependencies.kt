package io.github.waydefu.nyxel.feature.share

import io.github.waydefu.nyxel.core.DownloadController
import io.github.waydefu.nyxel.core.DownloadStore
import io.github.waydefu.nyxel.core.MediaEngine
import io.github.waydefu.nyxel.core.SettingsStore

/** What the share screen needs; `:app`'s Application implements it (features may not depend on `:app`). */
interface ShareDependencies {
    val engine: MediaEngine
    val settings: SettingsStore
    val store: DownloadStore
    val controller: DownloadController
}
