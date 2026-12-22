package io.github.waydefu.nyxel.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.FileUtils
import android.provider.MediaStore
import io.github.waydefu.nyxel.core.Failure
import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.FileNames
import io.github.waydefu.nyxel.core.MediaKind
import io.github.waydefu.nyxel.core.MediaLibrary
import io.github.waydefu.nyxel.core.Outcome
import io.github.waydefu.nyxel.core.PublishMeta
import io.github.waydefu.nyxel.core.Redactor
import io.github.waydefu.nyxel.core.SavedMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Pure decisions for [MediaStoreLibrary]. */
internal object MediaStorePaths {
    fun relativePath(kind: MediaKind) = if (kind == MediaKind.VIDEO) "Movies/Nyxel" else "Music/Nyxel"

    fun mimeType(extension: String, kind: MediaKind): String = when (extension.trimStart('.').lowercase()) {
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "m4a" -> "audio/mp4"
        "opus" -> "audio/ogg"
        "mp3" -> "audio/mpeg"
        else -> if (kind == MediaKind.VIDEO) "video/mp4" else "audio/mpeg" // MediaStore rejects a mime outside the collection
    }

    fun errorKind(e: Throwable): FailureKind {
        val text = generateSequence(e) { it.cause }.mapNotNull { it.message }.joinToString(" ")
        return if (text.contains("ENOSPC") || text.contains("No space left", ignoreCase = true)) FailureKind.STORAGE_FULL
        else FailureKind.STORAGE_DENIED
    }

    fun failure(e: Throwable): Failure {
        val kind = errorKind(e)
        return Failure(kind, Redactor.redact("${e.javaClass.simpleName}: ${e.message}"), retryable = kind == FailureKind.STORAGE_FULL)
    }
}

class MediaStoreLibrary(context: Context) : MediaLibrary {
    private val resolver = context.applicationContext.contentResolver

    override suspend fun publish(file: File, meta: PublishMeta): Outcome<SavedMedia> = withContext(Dispatchers.IO) {
        var uri: Uri? = null
        try {
            val name = FileNames.sanitize(meta.title, meta.extension)
            val collection = if (meta.kind == MediaKind.VIDEO) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, MediaStorePaths.mimeType(meta.extension, meta.kind))
                put(MediaStore.MediaColumns.RELATIVE_PATH, MediaStorePaths.relativePath(meta.kind))
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val target = resolver.insert(collection, values) ?: throw IOException("MediaStore insert returned null")
            uri = target
            val out = resolver.openOutputStream(target) ?: throw IOException("openOutputStream returned null")
            // Copies inside the kernel (sendfile) when both ends are real files; a plain loop otherwise.
            out.use { o -> file.inputStream().use { FileUtils.copy(it, o) } }
            resolver.update(target, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            // MediaStore renames on a collision ("name (1).mp4"); report the name that really exists.
            val finalName = resolver.query(target, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: name
            val saved = SavedMedia(target.toString(), finalName, file.length())
            file.delete()
            Outcome.Ok(saved)
        } catch (e: Exception) {
            uri?.let { runCatching { resolver.delete(it, null, null) } }
            if (e is CancellationException) throw e
            Outcome.Err(MediaStorePaths.failure(e))
        }
    }

    override suspend fun delete(media: SavedMedia): Outcome<Unit> = withContext(Dispatchers.IO) {
        try {
            resolver.delete(Uri.parse(media.contentUri), null, null) // 0 rows: already gone, which is the goal
            Outcome.Ok(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Outcome.Err(MediaStorePaths.failure(e))
        }
    }
}
