package io.github.waydefu.nyxel.engine.ytdlp

import io.github.waydefu.nyxel.core.EngineEvent
import io.github.waydefu.nyxel.core.Stage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class YtDlpProgressTest {
    @Test fun templateLine() {
        assertEquals(
            EngineEvent.Progress(Stage.DOWNLOADING, 0.25f, 250, 1000, 2048, 3),
            YtDlpProgress.parse("[nyxel] 250|1000|NA|2048.7|3.2"),
        )
    }

    @Test fun estimateAndNaValues() {
        assertEquals(
            EngineEvent.Progress(Stage.DOWNLOADING, 0.5f, 500, 1000, null, null),
            YtDlpProgress.parse("[nyxel] 500|NA|1000.0|NA|NA"),
        )
        assertEquals(
            EngineEvent.Progress(Stage.DOWNLOADING, null, 10, null, null, null),
            YtDlpProgress.parse("[nyxel] 10|NA|NA|NA|NA"),
        )
        assertNull(YtDlpProgress.parse("[nyxel] garbage"))
    }

    @Test fun stageLines() {
        val none = listOf(null, null, null, null, null)
        fun p(l: String) = YtDlpProgress.parse(l)!!.let { listOf(it.fraction, it.bytesDone, it.bytesTotal, it.speedBps, it.etaSec) to it.stage }
        assertEquals(none to Stage.MERGING, p("[Merger] Merging formats into \"a.mp4\""))
        for (s in listOf("[ExtractAudio]", "[VideoConvertor]", "[VideoRemuxer]")) assertEquals(none to Stage.CONVERTING, p("$s x"))
        for (s in listOf("[EmbedThumbnail]", "[EmbedSubtitle]", "[Metadata]")) assertEquals(none to Stage.EMBEDDING, p("$s x"))
    }

    @Test fun otherLinesAreNotProgress() {
        assertNull(YtDlpProgress.parse("/data/x/abc.mp4"))
        assertNull(YtDlpProgress.parse("[youtube] abc: Downloading webpage"))
        assertNull(YtDlpProgress.parse(""))
    }

    /** Real stdout of host yt-dlp 2026.12.06 run with the args from YtDlpArgs.buildArgs (Video 240p/30). */
    @Test fun realRunStdout() {
        val lines = fixture("run-video240.stdout").lines().filter { it.isNotBlank() }
        val events = lines.mapNotNull { YtDlpProgress.parse(it) }
        val dl = events.filter { it.stage == Stage.DOWNLOADING }
        assert(dl.isNotEmpty() && dl.all { it.bytesDone != null && it.bytesTotal != null })
        assertEquals(1f, dl.last().fraction)
        assertEquals(listOf(Stage.MERGING), events.map { it.stage }.filter { it != Stage.DOWNLOADING })
        assertEquals("/data/work/jNQXAC9IVRw.mp4", lines.last())
    }
}
