package io.github.waydefu.nyxel.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull

@JvmInline value class DownloadId(val value: String)

/** What the list and notifications show about a download, captured at enqueue time from [MediaInfo]. */
data class MediaSnapshot(
    val mediaId: String,
    val title: String,
    val uploader: String?,
    val thumbnailUrl: String?,
    val durationSec: Long?,
    val estimatedBytes: Long?,
)

data class DownloadRecord(
    val id: DownloadId,
    val url: SourceUrl,
    val choice: FormatChoice,
    val media: MediaSnapshot,
    val state: DownloadState,
    val createdAtMs: Long,
) {
    val kind: MediaKind get() = if (choice is FormatChoice.Audio) MediaKind.AUDIO else MediaKind.VIDEO
    fun request(auth: AuthContext = AuthContext.None) = DownloadRequest(url, choice, auth)
}

/** docs/ARCHITECTURE.md §5. The database is the only source of truth; WorkManager just runs it. */
sealed interface DownloadState {
    data object Queued : DownloadState
    data object Waiting : DownloadState
    data class Running(val progress: EngineEvent.Progress? = null) : DownloadState
    data object Paused : DownloadState
    data object Publishing : DownloadState
    data class Completed(val media: SavedMedia) : DownloadState
    data class Failed(val failure: Failure) : DownloadState
    data object Cancelled : DownloadState

    val isActive: Boolean get() = this !is Completed && this !is Cancelled && this !is Failed
}

sealed interface DownloadEvent {
    data object Blocked : DownloadEvent              // no network / Wi-Fi only / no free slot
    data object Unblocked : DownloadEvent
    data object Started : DownloadEvent
    data class Progressed(val progress: EngineEvent.Progress) : DownloadEvent
    data object Paused : DownloadEvent
    data object Resumed : DownloadEvent
    data object EngineFinished : DownloadEvent
    data class Published(val media: SavedMedia) : DownloadEvent
    data class Failed(val failure: Failure) : DownloadEvent
    data object Retry : DownloadEvent
    data object Cancel : DownloadEvent
    /** The process died mid-run (found by DownloadReconciler at start-up): run it again, partial files resume. */
    data object Interrupted : DownloadEvent
}

/** The whole state machine. Returns null for a transition that is not allowed; the caller logs and ignores it. */
fun DownloadState.on(event: DownloadEvent): DownloadState? = when (event) {
    DownloadEvent.Blocked -> if (this == DownloadState.Queued) DownloadState.Waiting else null
    DownloadEvent.Unblocked -> if (this == DownloadState.Waiting) DownloadState.Queued else null
    DownloadEvent.Started -> if (this == DownloadState.Queued) DownloadState.Running() else null
    is DownloadEvent.Progressed -> if (this is DownloadState.Running) DownloadState.Running(event.progress) else null
    DownloadEvent.Paused -> if (this is DownloadState.Running) DownloadState.Paused else null
    DownloadEvent.Resumed -> if (this == DownloadState.Paused) DownloadState.Queued else null
    DownloadEvent.EngineFinished -> if (this is DownloadState.Running) DownloadState.Publishing else null
    is DownloadEvent.Published -> if (this == DownloadState.Publishing) DownloadState.Completed(event.media) else null
    is DownloadEvent.Failed ->
        if (this is DownloadState.Running || this == DownloadState.Publishing) DownloadState.Failed(event.failure) else null
    DownloadEvent.Retry -> if (this is DownloadState.Failed) DownloadState.Queued else null
    DownloadEvent.Cancel -> when (this) {
        DownloadState.Queued, DownloadState.Waiting, is DownloadState.Running, DownloadState.Paused -> DownloadState.Cancelled
        else -> null
    }
    DownloadEvent.Interrupted ->
        if (this is DownloadState.Running || this == DownloadState.Publishing) DownloadState.Queued else null
}

/** Whether a download other than [except] is using the engine right now; its files must not be replaced under it. */
suspend fun DownloadStore.isEngineInUse(except: DownloadId? = null): Boolean =
    observeActive().firstOrNull().orEmpty().any { it.id != except && it.state is DownloadState.Running }

/** Whether [DownloadController.cancel] still does anything. */
val DownloadState.isCancellable: Boolean get() = on(DownloadEvent.Cancel) != null

/** Which queued downloads to start now: oldest first, while fewer than [maxConcurrent] are running. */
fun pickNext(records: List<DownloadRecord>, maxConcurrent: Int): List<DownloadId> {
    val busy = records.count { it.state is DownloadState.Running || it.state == DownloadState.Publishing }
    val free = (maxConcurrent - busy).coerceAtLeast(0)
    return records.filter { it.state == DownloadState.Queued }.sortedBy { it.createdAtMs }.take(free).map { it.id }
}

/** The queue as features see it; they never touch WorkManager. */
interface DownloadController {
    suspend fun enqueue(request: DownloadRequest, media: MediaSnapshot): DownloadId
    suspend fun retry(id: DownloadId)
    /** Stops the download and deletes its partial files. Too late once the file is being saved: then it completes. */
    suspend fun cancel(id: DownloadId)
    /** Takes the item off the list, whatever its state, with its partial files. A saved file stays. */
    suspend fun remove(id: DownloadId)
}

interface DownloadStore {
    fun observeActive(): Flow<List<DownloadRecord>>
    fun observeCompleted(): Flow<List<DownloadRecord>>
    /** Failed records, newest first; they are in neither of the other lists. */
    fun observeFailed(): Flow<List<DownloadRecord>>
    suspend fun get(id: DownloadId): DownloadRecord?
    suspend fun insert(record: DownloadRecord)
    /** Applies [on]; an illegal transition changes nothing and returns null. */
    suspend fun transition(id: DownloadId, event: DownloadEvent): DownloadState?
    /** Completed downloads of the same media, for the "already downloaded" prompt. */
    suspend fun findCompleted(mediaId: String): List<DownloadRecord>
    suspend fun delete(id: DownloadId)
}
