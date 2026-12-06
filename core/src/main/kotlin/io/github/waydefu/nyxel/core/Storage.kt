package io.github.waydefu.nyxel.core

import kotlinx.coroutines.flow.Flow
import java.io.File

/** Public folders: Movies/Nyxel and Music/Nyxel (docs/SPEC.md §5). */
interface MediaLibrary {
    /** Moves [file] into the shared collection under [FileNames.sanitize]; the source file is removed on success. */
    suspend fun publish(file: File, meta: PublishMeta): Outcome<SavedMedia>
    suspend fun delete(media: SavedMedia): Outcome<Unit>
}

data class PublishMeta(val kind: MediaKind, val title: String, val extension: String)

data class SavedMedia(val contentUri: String, val displayName: String, val bytes: Long)

interface SettingsStore {
    val settings: Flow<Settings>
    suspend fun update(transform: (Settings) -> Settings)
}

/** On-device log only (docs/SPEC.md §8). Implementations pass every message through [Redactor]. */
interface AppLog {
    fun info(tag: String, message: String)
    fun error(tag: String, message: String, cause: Throwable? = null)
    /** Packs the last days of logs into one file the user can share. */
    suspend fun export(): File
}
