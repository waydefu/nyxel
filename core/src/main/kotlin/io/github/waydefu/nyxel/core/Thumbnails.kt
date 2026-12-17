package io.github.waydefu.nyxel.core

/**
 * Thumbnail bytes (JPEG, PNG or WebP) for the format sheet and the list; decoding is the UI's job, so this stays free of
 * Android types. Every method returns null when there is no thumbnail or loading failed; callers show a placeholder.
 */
interface Thumbnails {
    /** The site's own thumbnail (`MediaInfo.thumbnailUrl`). Only https is fetched; results are cached on the device. */
    suspend fun fromUrl(url: String): ByteArray?

    /** The system's thumbnail of a saved file (`SavedMedia.contentUri`); works offline. */
    suspend fun fromMedia(contentUri: String): ByteArray?

    /** Placeholder-only implementation, the default until `:app` provides the real one. */
    object None : Thumbnails {
        override suspend fun fromUrl(url: String): ByteArray? = null
        override suspend fun fromMedia(contentUri: String): ByteArray? = null
    }
}
