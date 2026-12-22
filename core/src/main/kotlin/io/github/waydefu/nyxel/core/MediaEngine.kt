package io.github.waydefu.nyxel.core

import kotlinx.coroutines.flow.Flow
import java.io.File

/** The only interface that reaches yt-dlp (docs/ARCHITECTURE.md §3). */
interface MediaEngine {
    /** Reads title, uploader and the formats that actually exist. Never downloads media. */
    suspend fun probe(url: SourceUrl, auth: AuthContext = AuthContext.None): Outcome<MediaInfo>

    /**
     * A faster [probe] that may miss some formats, to run next to it and show something early (SPEC §3). Null when there
     * is no faster way for this site. A failure here says nothing about the video: only [probe] decides that.
     */
    suspend fun probeQuick(url: SourceUrl, auth: AuthContext = AuthContext.None): Outcome<MediaInfo>? = null

    /**
     * Cold flow. Cancelling the collection stops the process and keeps partial files in [workDir];
     * collecting again with the same request resumes. The last event is always [EngineEvent.Finished] or
     * [EngineEvent.Failed].
     */
    fun download(request: DownloadRequest, workDir: File): Flow<EngineEvent>

    /** Version reported by actually running the engine, so a broken Python/yt-dlp fails here. */
    suspend fun version(): Outcome<String>

    /** Installs the yt-dlp version released in this repository (SPEC §7), then runs it to prove that it works. */
    suspend fun update(): Outcome<EngineUpdate>
}

data class EngineUpdate(val from: String?, val to: String, val changed: Boolean)

data class MediaInfo(
    val mediaId: String,
    val title: String,
    val uploader: String?,
    val durationSec: Long?,
    val thumbnailUrl: String?,
    /** Only combinations the source really has, highest first. */
    val video: List<VideoOption>,
    val audio: List<AudioOption>,
)

/** [fps] is bucketed to 60 (above 30) or 30 (30 and below), the two values the menu distinguishes. */
data class VideoOption(val height: Int, val fps: Int, val hdr: Boolean, val estimatedBytes: Long?)

enum class AudioPreset { BEST_OPUS, M4A_AAC, MP3_320, MP3_128 }

data class AudioOption(val preset: AudioPreset, val estimatedBytes: Long?)

/** What the user picked, in meaning only (no yt-dlp syntax), so it can be stored and remembered. */
sealed interface FormatChoice {
    data class Video(val height: Int, val fps: Int, val hdr: Boolean) : FormatChoice
    data class Audio(val preset: AudioPreset) : FormatChoice
}

data class DownloadRequest(
    val url: SourceUrl,
    val choice: FormatChoice,
    val auth: AuthContext = AuthContext.None,
)

sealed interface EngineEvent {
    /** Any field may be null when the source does not report it. */
    data class Progress(
        val stage: Stage,
        val fraction: Float?,
        val bytesDone: Long?,
        val bytesTotal: Long?,
        val speedBps: Long?,
        val etaSec: Long?,
    ) : EngineEvent

    /** Final files, all inside the request's work directory. */
    data class Finished(val files: List<File>) : EngineEvent
    data class Failed(val failure: Failure) : EngineEvent
}

enum class Stage { DOWNLOADING, MERGING, CONVERTING, EMBEDDING, UPDATING_ENGINE }

/** Failures a newer yt-dlp may fix: the site changed its pages, or refuses the client an old version pretends to be. */
val FailureKind.mayNeedEngineUpdate: Boolean
    get() = this == FailureKind.ENGINE_OUTDATED || this == FailureKind.SITE_FAILED

/**
 * Updates the engine because of [failure]. Null means a newer version was installed, so the failed step is worth one more
 * try; otherwise the failure to show. Being up to date already means "update it" would be wrong advice: SITE_FAILED.
 */
suspend fun MediaEngine.updateBecauseOf(failure: Failure): Failure? {
    if (!failure.kind.mayNeedEngineUpdate) return failure
    return when (val r = update()) {
        is Outcome.Ok -> if (r.value.changed) null else failure.copy(kind = FailureKind.SITE_FAILED, retryable = true)
        is Outcome.Err -> failure
    }
}

/** Login state handed to the engine. Phase 1 only uses [None]; [CookieFile] comes with the browser (phase 3). */
sealed interface AuthContext {
    data object None : AuthContext
    data class CookieFile(val path: String) : AuthContext
}
