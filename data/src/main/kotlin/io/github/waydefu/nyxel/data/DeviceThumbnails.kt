package io.github.waydefu.nyxel.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import io.github.waydefu.nyxel.core.AppLog
import io.github.waydefu.nyxel.core.Thumbnails
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Pure rules of the thumbnail cache, so JVM tests cover them. */
internal object ThumbnailCache {
    const val MAX_BYTES = 2 * 1024 * 1024
    const val MAX_FILES = 300
    const val KEEP_FILES = 200

    /** Only https: the app talks to nothing but the media site (SPEC §8), and never in clear text. */
    fun accepts(url: String): Boolean = url.startsWith("https://") && url.length <= 2048

    fun fileName(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) } + ".img"

    /** Names to delete once there are more than [MAX_FILES]: the oldest, down to [KEEP_FILES]. */
    fun expired(files: List<Pair<String, Long>>): List<String> =
        if (files.size <= MAX_FILES) emptyList()
        else files.sortedBy { it.second }.take(files.size - KEEP_FILES).map { it.first }
}

/**
 * [Thumbnails] with the platform only (docs/ARCHITECTURE.md §9: no image library): `HttpURLConnection` for the site's
 * thumbnail, cached in `cacheDir/thumbs`, and `ContentResolver.loadThumbnail` for saved files.
 */
class DeviceThumbnails(context: Context, private val log: AppLog) : Thumbnails {
    private val app = context.applicationContext
    private val dir = File(app.cacheDir, "thumbs")

    override suspend fun fromUrl(url: String): ByteArray? {
        if (!ThumbnailCache.accepts(url)) return null
        return withContext(Dispatchers.IO) {
            val file = File(dir, ThumbnailCache.fileName(url))
            if (file.isFile) return@withContext runCatching { file.readBytes() }.getOrNull()
            try {
                fetch(url)?.also { bytes ->
                    dir.mkdirs()
                    file.writeBytes(bytes)
                    prune()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.error(TAG, "thumbnail fetch failed: $url ${e.javaClass.simpleName}") // AppLog keeps the host only
                null
            }
        }
    }

    private fun fetch(url: String): ByteArray? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            c.instanceFollowRedirects = true
            if (c.responseCode != HttpURLConnection.HTTP_OK) return null
            if (c.contentLengthLong > ThumbnailCache.MAX_BYTES) return null
            val out = ByteArrayOutputStream()
            c.inputStream.use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > ThumbnailCache.MAX_BYTES) throw IOException("thumbnail larger than limit")
                }
            }
            return out.toByteArray()
        } finally {
            c.disconnect()
        }
    }

    private fun prune() {
        val files = dir.listFiles()?.map { it.name to it.lastModified() }.orEmpty()
        ThumbnailCache.expired(files).forEach { File(dir, it).delete() }
    }

    override suspend fun fromMedia(contentUri: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val bitmap = app.contentResolver.loadThumbnail(Uri.parse(contentUri), Size(480, 270), null)
            ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null // no frame or no album art (audio without a cover): the caller falls back to the site's thumbnail
        }
    }

    private companion object { const val TAG = "Thumbnails" }
}
