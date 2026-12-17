package io.github.waydefu.nyxel.feature.settings

import io.github.waydefu.nyxel.core.AppLog
import io.github.waydefu.nyxel.core.MediaEngine

/** Implemented by the Application in `:app` (features may not depend on `:app`). */
interface SettingsDependencies {
    val engine: MediaEngine
    val log: AppLog
}
