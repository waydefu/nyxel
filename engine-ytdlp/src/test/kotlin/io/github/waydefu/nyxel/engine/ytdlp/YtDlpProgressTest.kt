package io.github.waydefu.nyxel.engine.ytdlp

import io.github.waydefu.nyxel.core.EngineEvent
import io.github.waydefu.nyxel.core.Stage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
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

    private val plan = """[nyxel-plan] [{"format_id": "137", "filesize": 900}, {"format_id": "140", "filesize_approx": 100.4}]"""

    @Test fun planLine() {
        assertEquals(listOf(YtDlpProgress.Part("137", 900), YtDlpProgress.Part("140", 100)), YtDlpProgress.parsePlan(plan))
        assertEquals(emptyList<YtDlpProgress.Part>(), YtDlpProgress.parsePlan("[nyxel-plan] []")) // a single file
        assertEquals(emptyList<YtDlpProgress.Part>(), YtDlpProgress.parsePlan("[nyxel-plan] NA"))
        assertNull(YtDlpProgress.parsePlan("[nyxel] 1|2|NA|NA|NA|137"))
    }

    @Test fun videoAndAudioShareOneProgress() {
        val t = YtDlpProgressTracker()
        assertNull(t.parse(plan))
        assertEquals(EngineEvent.Progress(Stage.DOWNLOADING, 0.45f, 450, 1000, 50, 11), t.parse("[nyxel] 450|900|NA|50|9|137"))
        assertEquals(0.9f, t.parse("[nyxel] 900|900|NA|50|0|137")!!.fraction)
        assertEquals(EngineEvent.Progress(Stage.DOWNLOADING, 0.95f, 950, 1000, 50, 1), t.parse("[nyxel] 50|100|NA|50|1|140"))
        assertEquals(1f, t.parse("[nyxel] 100|100|NA|NA|NA|140")!!.fraction)
        assertEquals(Stage.MERGING, t.parse("[Merger] Merging formats into \"a.mp4\"")!!.stage)
    }

    @Test fun unknownSizesCountFilesInstead() {
        val t = YtDlpProgressTracker()
        t.parse("""[nyxel-plan] [{"format_id": "v"}, {"format_id": "a"}]""")
        val first = t.parse("[nyxel] 50|100|NA|10|5|v")!!
        assertEquals(0.25f, first.fraction)
        assertNull(first.bytesTotal)
        assertEquals(0.5f, t.parse("[nyxel] 100|100|NA|10|0|v")!!.fraction)
        assertNull(t.parse("[nyxel] 1|NA|NA|NA|NA|a")!!.fraction)
    }

    @Test fun singleFileIsPassedThrough() {
        val t = YtDlpProgressTracker()
        t.parse("[nyxel-plan] []")
        assertEquals(YtDlpProgress.parse("[nyxel] 250|1000|NA|2048.7|3.2|18"), t.parse("[nyxel] 250|1000|NA|2048.7|3.2|18"))
    }

    /** yt-dlp 2026.12.12 with today's args on a local HLS stream + m4a whose announced sizes are far too large. */
    @Test fun realRunOfTwoFilesNeverGoesBack() {
        val lines = fixture("run-hls-two-files.stdout").lines()
        val perFile = lines.mapNotNull { YtDlpProgress.parse(it)?.fraction }
        assertTrue(perFile.zipWithNext().any { (a, b) -> b < a }) // what the ring used to show
        val t = YtDlpProgressTracker()
        val overall = lines.mapNotNull { t.parse(it) }.filter { it.stage == Stage.DOWNLOADING }
        assertEquals(perFile.size, overall.size)
        assertTrue(overall.zipWithNext().all { (a, b) -> b.fraction!! >= a.fraction!! })
        assertEquals(1f, overall.last().fraction)
    }
}
