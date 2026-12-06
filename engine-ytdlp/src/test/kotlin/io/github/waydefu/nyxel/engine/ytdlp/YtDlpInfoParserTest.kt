package io.github.waydefu.nyxel.engine.ytdlp

import io.github.waydefu.nyxel.core.AudioOption
import io.github.waydefu.nyxel.core.AudioPreset
import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.MediaInfo
import io.github.waydefu.nyxel.core.Outcome
import io.github.waydefu.nyxel.core.VideoOption
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

internal fun fixture(name: String): String =
    YtDlpInfoParserTest::class.java.getResource("/fixtures/$name")!!.readText()

class YtDlpInfoParserTest {
    private fun ok(name: String) = (YtDlpInfoParser.parse(fixture(name)) as Outcome.Ok<MediaInfo>).value
    private fun kind(json: String) = (YtDlpInfoParser.parse(json) as Outcome.Err).failure.kind

    @Test fun bigBuckBunny() {
        val i = ok("bigbuckbunny.json")
        assertEquals("aqz-KE-bpKQ", i.mediaId)
        assertEquals("Blender", i.uploader)
        assertEquals(635L, i.durationSec)
        // Hand-computed: video part + audio part. 1080/60 = avc1 299 (257619653) + m4a 140 (10271496);
        // 2160/60 = av01 401 (712445280, what yt-dlp itself picks) + largest opus (251-drc, 10258925).
        assertEquals(
            listOf(
                VideoOption(2160, 60, false, 722704205L),
                VideoOption(1440, 60, false, 322813238L),
                VideoOption(1080, 60, false, 267891149L),
                VideoOption(720, 60, false, 160796363L),
                VideoOption(480, 30, false, 38478640L),
                VideoOption(360, 30, false, 28565606L),
                VideoOption(240, 30, false, 19594979L),
                VideoOption(144, 30, false, 14595389L),
            ),
            i.video,
        )
        assertEquals(
            listOf(
                AudioOption(AudioPreset.BEST_OPUS, 10258925L),
                AudioOption(AudioPreset.M4A_AAC, 10271496L),
                AudioOption(AudioPreset.MP3_320, 25_400_000L),
                AudioOption(AudioPreset.MP3_128, 10_160_000L),
            ),
            i.audio,
        )
    }

    @Test fun zoo() {
        val i = ok("zoo.json")
        assertEquals(listOf(VideoOption(240, 30, false, 742369L), VideoOption(144, 30, false, 504566L)), i.video)
        assertEquals(listOf(255427L, 309288L, 760000L, 304000L), i.audio.map { it.estimatedBytes })
    }

    @Test fun hdrSortsAndFallsBackToApproxSize() {
        val i = ok("hdr.json")
        assertEquals("Chan", i.uploader)
        assertEquals(
            listOf(
                VideoOption(2160, 60, true, 901_000_000L),
                VideoOption(1080, 30, true, 42_000_000L),
                VideoOption(1080, 30, false, 52_000_000L),
                VideoOption(720, 30, false, null),
            ),
            i.video,
        )
        assertEquals(listOf(1_000_000L, 2_000_000L, 4_000_000L, 1_600_000L), i.audio.map { it.estimatedBytes })
    }

    @Test fun progressiveOnly() {
        val i = ok("progressive.json")
        assertEquals(null, i.uploader)
        assertEquals(10L, i.durationSec)
        assertEquals(listOf(VideoOption(720, 30, false, null), VideoOption(360, 30, false, 3_000_000L)), i.video)
        assertEquals(listOf(null, null, 400_000L, 160_000L), i.audio.map { it.estimatedBytes })
    }

    @Test fun errors() {
        assertEquals(FailureKind.ENGINE_BROKEN, kind("not json"))
        assertEquals(FailureKind.ENGINE_BROKEN, kind("[1]"))
        assertEquals(FailureKind.ENGINE_OUTDATED, kind("""{"title":"x"}"""))
        assertEquals(FailureKind.ENGINE_OUTDATED, kind("""{"id":"x","title":null}"""))
        val p = YtDlpInfoParser.parse("""{"_type":"playlist","id":"p","title":"t"}""") as Outcome.Err
        assertEquals(FailureKind.UNSUPPORTED_SITE, p.failure.kind)
        assertEquals("playlist", p.failure.detail)
    }

    @Test fun noFormatsIsStillOk() {
        val i = (YtDlpInfoParser.parse("""{"id":"x","title":"t"}""") as Outcome.Ok<MediaInfo>).value
        assertEquals(emptyList<VideoOption>(), i.video)
        assertEquals(emptyList<AudioOption>(), i.audio)
    }
}
