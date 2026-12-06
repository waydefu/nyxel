package io.github.waydefu.nyxel.data

import io.github.waydefu.nyxel.core.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DownloadRowTest {
    private fun record(choice: FormatChoice, state: DownloadState) = DownloadRecord(
        DownloadId("d1"), SourceUrl.parse("https://example.com/watch?v=1")!!, choice,
        MediaSnapshot("m1", "標題", "up", "https://example.com/t.jpg", 61, 1000), state, 42,
    )

    private val states = listOf(
        DownloadState.Queued, DownloadState.Waiting, DownloadState.Running(), DownloadState.Paused, DownloadState.Publishing,
        DownloadState.Completed(SavedMedia("content://media/1", "a.mp4", 9)),
        DownloadState.Failed(Failure(FailureKind.STORAGE_FULL, "no space", true)),
        DownloadState.Failed(Failure(FailureKind.UNKNOWN, null, false)),
        DownloadState.Cancelled,
    )

    @Test fun `every state round-trips for both choices`() {
        for (choice in listOf(FormatChoice.Video(1080, 60, true), FormatChoice.Audio(AudioPreset.MP3_128)))
            for (s in states) {
                val r = record(choice, s)
                assertEquals(r, r.toRow().toRecord(), "$choice $s")
            }
    }

    @Test fun `running progress is dropped`() {
        val p = EngineEvent.Progress(Stage.DOWNLOADING, 0.5f, 1, 2, 3, 4)
        val back = record(FormatChoice.Audio(AudioPreset.M4A_AAC), DownloadState.Running(p)).toRow().toRecord()
        assertEquals(DownloadState.Running(null), back!!.state)
    }

    @Test fun `moving on from failed clears the failure columns`() {
        val row = record(FormatChoice.Audio(AudioPreset.M4A_AAC), DownloadState.Failed(Failure(FailureKind.NETWORK, "x", true)))
            .toRow().withState(DownloadState.Queued)
        assertNull(row.failureKind)
        assertEquals("QUEUED", row.state)
    }

    @Test fun `unreadable row gives null`() {
        val row = record(FormatChoice.Audio(AudioPreset.M4A_AAC), DownloadState.Queued).toRow()
        assertNull(row.copy(state = "BOGUS").toRecord())
        assertNull(row.copy(audioPreset = "NOPE").toRecord())
    }
}
