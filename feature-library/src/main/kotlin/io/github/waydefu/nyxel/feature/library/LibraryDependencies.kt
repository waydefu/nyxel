package io.github.waydefu.nyxel.feature.library

import io.github.waydefu.nyxel.core.DownloadController
import io.github.waydefu.nyxel.core.DownloadStore
import io.github.waydefu.nyxel.core.MediaLibrary
import io.github.waydefu.nyxel.core.Thumbnails

/** Implemented by the Application in `:app`. */
interface LibraryDependencies {
    val store: DownloadStore
    val controller: DownloadController
    val library: MediaLibrary
    val thumbnails: Thumbnails get() = Thumbnails.None
}
