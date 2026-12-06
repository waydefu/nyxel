package io.github.waydefu.nyxel.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** docs/ARCHITECTURE.md §5: every state × event pair, so an accidental new arrow fails here. */
class DownloadStateTest {
    private val progress = EngineEvent.Progress(Stage.DOWNLOADING, 0.5f, 5, 10, 1, 5)
    private val media = SavedMedia("content://m/1", "a.mp4", 10)
    private val failure = Failure(FailureKind.NETWORK, null, retryable = true)

    private val states = listOf(
        DownloadState.Queued, DownloadState.Waiting, DownloadState.Running(), DownloadState.Paused,
        DownloadState.Publishing, DownloadState.Completed(media), DownloadState.Failed(failure), DownloadState.Cancelled,
    )
    private val events = listOf(
        DownloadEvent.Blocked, DownloadEvent.Unblocked, DownloadEvent.Started, DownloadEvent.Progressed(progress),
        DownloadEvent.Paused, DownloadEvent.Resumed, DownloadEvent.EngineFinished, DownloadEvent.Published(media),
        DownloadEvent.Failed(failure), DownloadEvent.Retry, DownloadEvent.Cancel, DownloadEvent.Interrupted,
    )

    private fun name(x: Any) = x::class.simpleName!!

    private val allowed: Map<Pair<String, String>, DownloadState> = mapOf(
        ("Queued" to "Blocked") to DownloadState.Waiting,
        ("Waiting" to "Unblocked") to DownloadState.Queued,
        ("Queued" to "Started") to DownloadState.Running(),
        ("Running" to "Progressed") to DownloadState.Running(progress),
        ("Running" to "Paused") to DownloadState.Paused,
        ("Paused" to "Resumed") to DownloadState.Queued,
        ("Running" to "EngineFinished") to DownloadState.Publishing,
        ("Publishing" to "Published") to DownloadState.Completed(media),
        ("Running" to "Failed") to DownloadState.Failed(failure),
        ("Publishing" to "Failed") to DownloadState.Failed(failure),
        ("Failed" to "Retry") to DownloadState.Queued,
        ("Queued" to "Cancel") to DownloadState.Cancelled,
        ("Waiting" to "Cancel") to DownloadState.Cancelled,
        ("Running" to "Cancel") to DownloadState.Cancelled,
        ("Paused" to "Cancel") to DownloadState.Cancelled,
        ("Running" to "Interrupted") to DownloadState.Queued,
        ("Publishing" to "Interrupted") to DownloadState.Queued,
    )

    @Test fun `every state and event pair matches the diagram`() {
        for (s in states) for (e in events) {
            assertEquals(allowed[name(s) to name(e)], s.on(e), "${name(s)} + ${name(e)}")
        }
    }

    @Test fun `only completed, failed and cancelled are inactive`() =
        assertEquals(listOf("Completed", "Failed", "Cancelled"), states.filterNot { it.isActive }.map(::name))

    private fun rec(id: String, state: DownloadState, at: Long) = DownloadRecord(
        DownloadId(id), SourceUrl.parse("https://example.com/v")!!, FormatChoice.Audio(AudioPreset.MP3_128),
        MediaSnapshot("m", "t", null, null, null, null), state, at,
    )

    @Test fun `pickNext starts oldest queued within free slots`() {
        val records = listOf(
            rec("run", DownloadState.Running(), 1), rec("q3", DownloadState.Queued, 30),
            rec("q1", DownloadState.Queued, 10), rec("q2", DownloadState.Queued, 20), rec("w", DownloadState.Waiting, 5),
        )
        assertEquals(listOf("q1", "q2"), pickNext(records, maxConcurrent = 3).map { it.value })
    }

    @Test fun `pickNext counts publishing as busy and never goes negative`() {
        val records = listOf(rec("p", DownloadState.Publishing, 1), rec("r", DownloadState.Running(), 2), rec("q", DownloadState.Queued, 3))
        assertEquals(emptyList<DownloadId>(), pickNext(records, maxConcurrent = 1))
    }

    @Test fun `record kind follows the choice`() =
        assertEquals(MediaKind.AUDIO, rec("a", DownloadState.Queued, 0).kind)
}
