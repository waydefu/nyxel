package io.github.waydefu.nyxel.testing

import io.github.waydefu.nyxel.core.*
import java.io.File

/** Records published files; [result] can be set to an Err to script a publish failure. Does not touch the file. */
class FakeMediaLibrary(var result: Outcome<SavedMedia>? = null) : MediaLibrary {
    val published = mutableListOf<Pair<File, PublishMeta>>()
    val deleted = mutableListOf<SavedMedia>()

    override suspend fun publish(file: File, meta: PublishMeta): Outcome<SavedMedia> {
        published += file to meta
        return result ?: Outcome.Ok(SavedMedia("content://fake/${file.name}", file.name, file.length()))
    }

    override suspend fun delete(media: SavedMedia): Outcome<Unit> { deleted += media; return Outcome.Ok(Unit) }
}
