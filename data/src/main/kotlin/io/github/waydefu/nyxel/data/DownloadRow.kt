package io.github.waydefu.nyxel.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.waydefu.nyxel.core.AudioPreset
import io.github.waydefu.nyxel.core.DownloadId
import io.github.waydefu.nyxel.core.DownloadRecord
import io.github.waydefu.nyxel.core.DownloadState
import io.github.waydefu.nyxel.core.Failure
import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.FormatChoice
import io.github.waydefu.nyxel.core.MediaSnapshot
import io.github.waydefu.nyxel.core.SavedMedia
import io.github.waydefu.nyxel.core.SourceUrl

/** One flat row per download. Running progress is not stored (see [RoomDownloadStore]). */
@Entity(tableName = "downloads", indices = [Index("state"), Index("mediaId")])
internal data class DownloadRow(
    @PrimaryKey val id: String,
    val url: String,
    val videoHeight: Int?,
    val videoFps: Int?,
    val videoHdr: Boolean?,
    val audioPreset: String?,
    val mediaId: String,
    val title: String,
    val uploader: String?,
    val thumbnailUrl: String?,
    val durationSec: Long?,
    val estimatedBytes: Long?,
    val state: String,
    val failureKind: String?,
    val failureDetail: String?,
    val failureRetryable: Boolean?,
    val savedUri: String?,
    val savedName: String?,
    val savedBytes: Long?,
    val createdAtMs: Long,
)

internal fun DownloadRecord.toRow(): DownloadRow {
    val video = choice as? FormatChoice.Video
    val audio = choice as? FormatChoice.Audio
    return DownloadRow(
        id = id.value, url = url.value,
        videoHeight = video?.height, videoFps = video?.fps, videoHdr = video?.hdr, audioPreset = audio?.preset?.name,
        mediaId = media.mediaId, title = media.title, uploader = media.uploader, thumbnailUrl = media.thumbnailUrl,
        durationSec = media.durationSec, estimatedBytes = media.estimatedBytes,
        state = "", failureKind = null, failureDetail = null, failureRetryable = null,
        savedUri = null, savedName = null, savedBytes = null, createdAtMs = createdAtMs,
    ).withState(state)
}

/** Replaces every state column; Running's progress is dropped on purpose. */
internal fun DownloadRow.withState(s: DownloadState): DownloadRow {
    val cleared = copy(
        failureKind = null, failureDetail = null, failureRetryable = null,
        savedUri = null, savedName = null, savedBytes = null,
    )
    return when (s) {
        DownloadState.Queued -> cleared.copy(state = "QUEUED")
        DownloadState.Waiting -> cleared.copy(state = "WAITING")
        is DownloadState.Running -> cleared.copy(state = "RUNNING")
        DownloadState.Paused -> cleared.copy(state = "PAUSED")
        DownloadState.Publishing -> cleared.copy(state = "PUBLISHING")
        is DownloadState.Completed -> cleared.copy(
            state = "COMPLETED", savedUri = s.media.contentUri, savedName = s.media.displayName, savedBytes = s.media.bytes,
        )
        is DownloadState.Failed -> cleared.copy(
            state = "FAILED", failureKind = s.failure.kind.name, failureDetail = s.failure.detail,
            failureRetryable = s.failure.retryable,
        )
        DownloadState.Cancelled -> cleared.copy(state = "CANCELLED")
    }
}

/** Null for a row this build cannot read (unknown enum name, bad URL); callers skip it instead of crashing. */
internal fun DownloadRow.toRecord(): DownloadRecord? {
    val sourceUrl = SourceUrl.parse(url) ?: return null
    val choice: FormatChoice = when {
        videoHeight != null && videoFps != null && videoHdr != null -> FormatChoice.Video(videoHeight, videoFps, videoHdr)
        audioPreset != null -> FormatChoice.Audio(enumOrNull<AudioPreset>(audioPreset) ?: return null)
        else -> return null
    }
    val parsed: DownloadState = when (state) {
        "QUEUED" -> DownloadState.Queued
        "WAITING" -> DownloadState.Waiting
        "RUNNING" -> DownloadState.Running()
        "PAUSED" -> DownloadState.Paused
        "PUBLISHING" -> DownloadState.Publishing
        "COMPLETED" -> DownloadState.Completed(SavedMedia(savedUri ?: return null, savedName ?: return null, savedBytes ?: return null))
        "FAILED" -> DownloadState.Failed(
            Failure(enumOrNull<FailureKind>(failureKind) ?: return null, failureDetail, failureRetryable ?: false),
        )
        "CANCELLED" -> DownloadState.Cancelled
        else -> return null
    }
    return DownloadRecord(
        id = DownloadId(id), url = sourceUrl, choice = choice,
        media = MediaSnapshot(mediaId, title, uploader, thumbnailUrl, durationSec, estimatedBytes),
        state = parsed, createdAtMs = createdAtMs,
    )
}

private inline fun <reified E : Enum<E>> enumOrNull(name: String?): E? = enumValues<E>().firstOrNull { it.name == name }
