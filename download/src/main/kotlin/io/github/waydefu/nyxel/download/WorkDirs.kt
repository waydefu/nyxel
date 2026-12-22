package io.github.waydefu.nyxel.download

import android.content.Context
import android.os.storage.StorageManager
import androidx.annotation.WorkerThread
import io.github.waydefu.nyxel.core.DownloadId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Where partial downloads live: one directory per download under [root]. They can be gigabytes and nothing else shows or
 * clears them, so a directory goes as soon as its record is completed, cancelled or removed; [sweep] catches the rest.
 */
class WorkDirs(private val root: File) {
    fun of(id: DownloadId) = File(root, id.value)

    suspend fun discard(id: DownloadId) {
        withContext(Dispatchers.IO) { of(id).deleteRecursively() }
    }

    /** Deletes every directory for which [needed] is false; returns how many. */
    suspend fun sweep(needed: suspend (DownloadId) -> Boolean): Int = withContext(Dispatchers.IO) {
        root.listFiles().orEmpty().filterNot { needed(DownloadId(it.name)) }.count { it.deleteRecursively() }
    }
}

/**
 * Whether [bytes] fit in the app's private storage, which saved files share. The system deletes cached files of other apps
 * to make them fit, as it would for any large download: free space alone would report "full" too early.
 */
@WorkerThread
fun Context.makeRoomFor(bytes: Long): Boolean {
    val storage = getSystemService(StorageManager::class.java)
    return try {
        storage.allocateBytes(StorageManager.UUID_DEFAULT, bytes)
        true
    } catch (_: IOException) {
        false
    }
}
