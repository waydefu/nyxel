package io.github.waydefu.nyxel.feature.library

import io.github.waydefu.nyxel.core.*
import androidx.compose.ui.unit.dp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GaugeTest {
    private fun rec(id: String, state: DownloadState) = DownloadRecord(
        DownloadId(id), SourceUrl.parse("https://example.com/$id")!!, FormatChoice.Video(1080, 30, false),
        MediaSnapshot(id, "T$id", null, null, null, null), state, 0,
    )

    private fun running(id: String, stage: Stage, fraction: Float?, speed: Long? = null) =
        rec(id, DownloadState.Running(EngineEvent.Progress(stage, fraction, 0, null, speed, null)))

    private fun gauge(vararg active: DownloadRecord, completed: List<DownloadRecord> = emptyList()) =
        gaugeInput(buildLibraryState(active.toList(), listOf(rec("bad", DownloadState.Failed(Failure(FailureKind.NETWORK, null, true)))), completed))

    @Test fun ringIsTheMeanOfWhatIsUnderWay() {
        val g = gauge(
            running("a", Stage.DOWNLOADING, 0.5f, 1_000), running("b", Stage.DOWNLOADING, 0.25f, 500),
            rec("q", DownloadState.Queued), rec("p", DownloadState.Paused),
        )
        assertEquals(0.375f, g.fraction, 1e-6f)
        assertEquals(2, g.downloading)
        assertEquals(2, g.waiting)
        assertEquals(1_500L, g.speedBps)
    }

    @Test fun mergingAndSavingCountAsFetched() {
        val g = gauge(running("m", Stage.MERGING, 0.1f), rec("s", DownloadState.Publishing), running("d", Stage.DOWNLOADING, 0f, 1))
        assertEquals(2, g.finishing)
        assertEquals(1, g.downloading)
        assertEquals(2f / 3f, g.fraction, 1e-6f)
    }

    @Test fun unknownSizeCountsAsNothingFetchedYet() = assertEquals(0f, gauge(running("a", Stage.DOWNLOADING, null, 5)).fraction)

    @Test fun nothingUnderWayIsAnEmptyRing() {
        val g = gauge(completed = listOf(rec("g", DownloadState.Completed(SavedMedia("content://m/1", "a.mp4", 10)))))
        assertEquals(0f, g.fraction)
        assertEquals(0, g.downloading + g.finishing + g.waiting)
        assertEquals(1, g.finished)
    }

    @Test fun gaugeLeavesRoomForTheNumbers() {
        assertTrue(gaugeWidth(379.dp, 1f)!! > 180.dp)
        assertEquals(200.dp, gaugeWidth(608.dp, 1f)) // a tablet: the list keeps its height
        assertNotNull(gaugeWidth(280.dp, 1f))
        assertNull(gaugeWidth(280.dp, 1.3f))
        assertNull(gaugeWidth(608.dp, 1.5f))
    }
}
