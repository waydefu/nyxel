package io.github.waydefu.nyxel.feature.library

import io.github.waydefu.nyxel.core.DownloadRecord
import io.github.waydefu.nyxel.core.DownloadState
import io.github.waydefu.nyxel.core.DownloadId
import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.MediaKind
import io.github.waydefu.nyxel.core.SourceUrl
import io.github.waydefu.nyxel.core.Stage
import io.github.waydefu.nyxel.ui.RingStage

data class LibraryUiState(
    /** Active records (oldest first) followed by failed ones (newest first). */
    val downloading: List<DownloadRecord> = emptyList(),
    val completed: List<DownloadRecord> = emptyList(),
    val totalSpeedBps: Long = 0,
    val runningCount: Int = 0,
    /** Queued, Waiting and Paused. */
    val waitingCount: Int = 0,
    /** Set when deleting the file failed; the record is kept. */
    val deleteError: FailureKind? = null,
)

sealed interface LibraryEvent {
    data class Retry(val id: DownloadId) : LibraryEvent
    data class Cancel(val id: DownloadId) : LibraryEvent
    data class Delete(val id: DownloadId, val alsoFile: Boolean) : LibraryEvent
    data object DismissError : LibraryEvent
}

fun buildLibraryState(
    active: List<DownloadRecord>,
    failed: List<DownloadRecord>,
    completed: List<DownloadRecord>,
    deleteError: FailureKind? = null,
): LibraryUiState {
    val running = active.mapNotNull { (it.state as? DownloadState.Running) }
    return LibraryUiState(
        downloading = active + failed,
        completed = completed,
        totalSpeedBps = running.sumOf { it.progress?.speedBps ?: 0L },
        runningCount = running.size,
        waitingCount = active.count {
            it.state == DownloadState.Queued || it.state == DownloadState.Waiting || it.state == DownloadState.Paused
        },
        deleteError = deleteError,
    )
}

/**
 * Ring fill 0..1; a null fraction falls back to bytes. Null when something is going on without a known end: starting up,
 * an unknown size, merging, converting, saving. Nothing going on (queued, paused) is an empty ring.
 */
fun ringFraction(state: DownloadState): Float? {
    if (state == DownloadState.Publishing) return null
    if (state !is DownloadState.Running) return 0f
    val p = state.progress ?: return null
    if (p.stage != Stage.DOWNLOADING) return null
    val f = p.fraction ?: p.bytesTotal?.takeIf { it > 0 }?.let { (p.bytesDone ?: 0L).toFloat() / it }
    return f?.coerceIn(0f, 1f)
}

/** Which ring the item shows; [ringFraction] fills it. */
fun ringStage(state: DownloadState): RingStage = when (state) {
    DownloadState.Queued, DownloadState.Waiting -> RingStage.WAITING
    DownloadState.Paused -> RingStage.PAUSED
    DownloadState.Publishing -> RingStage.SAVING
    is DownloadState.Running -> when (state.progress?.stage) {
        Stage.MERGING, Stage.CONVERTING, Stage.EMBEDDING -> RingStage.PROCESSING
        Stage.DOWNLOADING, Stage.UPDATING_ENGINE, null ->
            if (ringFraction(state) == null) RingStage.UNKNOWN else RingStage.DOWNLOADING
    }
    is DownloadState.Failed, is DownloadState.Completed, DownloadState.Cancelled -> RingStage.WAITING // these show no ring
}

enum class ItemAction { OPEN, SHARE, DELETE }

/** What the ⋮ menu offers. A failed download has no file to open or share; an active one has its cancel button. */
fun itemActions(state: DownloadState): List<ItemAction> = when (state) {
    is DownloadState.Completed -> ItemAction.entries
    else -> emptyList() // a failed item has no file, and its remove and retry buttons are in sight
}

/** The first link among the clipboard's entries, or null. */
fun pastedLink(entries: List<CharSequence?>): SourceUrl? = SourceUrl.parse(entries.filterNotNull().joinToString("\n"))

fun DownloadRecord.mimeHint(): String = if (kind == MediaKind.AUDIO) "audio/*" else "video/*"

internal fun stageStringRes(state: DownloadState): Int = when (state) {
    DownloadState.Queued -> R.string.stage_queued
    DownloadState.Waiting -> R.string.stage_waiting
    DownloadState.Paused -> R.string.stage_paused
    DownloadState.Publishing -> R.string.stage_publishing
    is DownloadState.Running -> when (state.progress?.stage) {
        Stage.MERGING -> R.string.stage_merging
        Stage.CONVERTING -> R.string.stage_converting
        Stage.EMBEDDING -> R.string.stage_embedding
        Stage.UPDATING_ENGINE -> R.string.stage_updating_engine
        Stage.DOWNLOADING, null -> R.string.stage_downloading
    }
    is DownloadState.Failed, is DownloadState.Completed, DownloadState.Cancelled -> R.string.stage_downloading
}
