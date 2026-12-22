package io.github.waydefu.nyxel.feature.share

import io.github.waydefu.nyxel.core.AudioOption
import io.github.waydefu.nyxel.core.AudioPreset
import io.github.waydefu.nyxel.core.FormatChoice
import io.github.waydefu.nyxel.core.MediaInfo
import io.github.waydefu.nyxel.core.MediaKind
import io.github.waydefu.nyxel.core.Settings
import io.github.waydefu.nyxel.core.VideoOption
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** One case per rule in docs/SPEC.md §3 point 3, plus the listing rules of point 2. */
class FormatMenuTest {
    private fun v(h: Int, fps: Int = 30, hdr: Boolean = false) = VideoOption(h, fps, hdr, estimatedBytes = h * 1000L)
    private fun info(video: List<VideoOption>, audio: List<AudioPreset> = AudioPreset.entries) = MediaInfo(
        mediaId = "id", title = "t", uploader = null, durationSec = 60, thumbnailUrl = null,
        video = video, audio = audio.map { AudioOption(it, null) },
    )
    private val full = info(listOf(v(2160, 60), v(1080, 60), v(1080), v(720), v(480), v(360), v(240), v(144)))

    private fun FormatMenu.kinds() = sections.map { it.kind }
    private fun FormatMenu.highlighted(kind: MediaKind) =
        sections.first { it.kind == kind }.rows.singleOrNull { it.highlighted }?.choice
    private fun FormatMenu.videoRows() = sections.first { it.kind == MediaKind.VIDEO }.rows.map { it.choice }

    @Test fun `first use puts video first and highlights nothing`() {
        val menu = FormatMenu.build(full, Settings())
        assertEquals(listOf(MediaKind.VIDEO, MediaKind.AUDIO), menu.kinds())
        assertEquals(0, menu.sections.sumOf { s -> s.rows.count { it.highlighted } })
    }

    @Test fun `video stays first whatever was used last`() {
        for (kind in MediaKind.entries) {
            assertEquals(listOf(MediaKind.VIDEO, MediaKind.AUDIO), FormatMenu.build(full, Settings(lastKind = kind)).kinds())
        }
    }

    @Test fun `only the row used last is highlighted when both kinds are remembered`() {
        val both = Settings(MediaKind.AUDIO, FormatChoice.Video(720, 30, false), AudioPreset.MP3_320)
        val audio = FormatMenu.build(full, both)
        assertEquals(FormatChoice.Audio(AudioPreset.MP3_320), audio.highlighted(MediaKind.AUDIO))
        assertNull(audio.highlighted(MediaKind.VIDEO))
        val video = FormatMenu.build(full, both.copy(lastKind = MediaKind.VIDEO))
        assertEquals(FormatChoice.Video(720, 30, false), video.highlighted(MediaKind.VIDEO))
        assertNull(video.highlighted(MediaKind.AUDIO))
    }

    @Test fun `last video is highlighted without reordering rows`() {
        val first = FormatMenu.build(full, Settings())
        val menu = FormatMenu.build(full, Settings(lastVideo = FormatChoice.Video(720, 30, false)))
        assertEquals(FormatChoice.Video(720, 30, false), menu.highlighted(MediaKind.VIDEO))
        assertEquals(first.videoRows(), menu.videoRows())
    }

    @Test fun `missing last quality highlights the highest lower one`() {
        val menu = FormatMenu.build(full, Settings(lastVideo = FormatChoice.Video(1440, 60, false)))
        assertEquals(FormatChoice.Video(1080, 60, false), menu.highlighted(MediaKind.VIDEO))
    }

    @Test fun `same height at lower fps counts as lower`() {
        val src = info(listOf(v(2160, 60), v(1080), v(720, 60)))
        val menu = FormatMenu.build(src, Settings(lastVideo = FormatChoice.Video(1080, 60, false)))
        assertEquals(FormatChoice.Video(1080, 30, false), menu.highlighted(MediaKind.VIDEO))
    }

    @Test fun `last hdr falls back to sdr at the same height and fps`() {
        val src = info(listOf(v(2160, 60), v(1080, 60)))
        val menu = FormatMenu.build(src, Settings(lastVideo = FormatChoice.Video(2160, 60, true)))
        assertEquals(FormatChoice.Video(2160, 60, false), menu.highlighted(MediaKind.VIDEO))
    }

    @Test fun `never picks upward`() {
        val src = info(listOf(v(1080), v(720)))
        assertNull(FormatMenu.build(src, Settings(lastVideo = FormatChoice.Video(480, 30, false))).highlighted(MediaKind.VIDEO))
    }

    @Test fun `last audio preset is highlighted`() {
        val menu = FormatMenu.build(full, Settings(lastAudio = AudioPreset.MP3_320))
        assertEquals(FormatChoice.Audio(AudioPreset.MP3_320), menu.highlighted(MediaKind.AUDIO))
    }

    @Test fun `30 and 60 fps at one height are both listed, below 360p dropped when taller exists`() {
        assertEquals(
            listOf(2160 to 60, 1080 to 60, 1080 to 30, 720 to 30, 480 to 30, 360 to 30),
            FormatMenu.build(full, Settings()).videoRows().map { (it as FormatChoice.Video).let { c -> c.height to c.fps } },
        )
    }

    @Test fun `low resolution only source still lists its heights`() {
        val src = info(listOf(v(240), v(144)))
        assertEquals(2, FormatMenu.build(src, Settings()).videoRows().size)
    }

    @Test fun `empty section is hidden`() {
        assertEquals(listOf(MediaKind.VIDEO), FormatMenu.build(info(listOf(v(720)), audio = emptyList()), Settings()).kinds())
    }

    @Test fun `formats found later go to the end and move nothing`() {
        val early = info(listOf(v(1080), v(480)), listOf(AudioPreset.M4A_AAC))
        val before = FormatMenu.build(early, Settings())
        val after = FormatMenu.build(info(listOf(v(1080), v(720), v(480), v(240))), Settings(), shown = early)
        assertEquals(before.sections.map { s -> s.rows.map { it.choice } }, after.sections.map { s -> s.rows.map { it.choice } })
        val others = AudioPreset.entries.filter { it != AudioPreset.M4A_AAC }.map { FormatChoice.Audio(it) }
        assertEquals(listOf(FormatChoice.Video(720, 30, false)) + others, after.late.map { it.choice })
        assertEquals(emptyList<FormatMenu.Row>(), before.late)
    }

    @Test fun `the star moves to the last choice when that is found later`() {
        val early = info(listOf(v(1080), v(480)))
        val last = Settings(lastVideo = FormatChoice.Video(720, 30, false))
        assertEquals(FormatChoice.Video(480, 30, false), FormatMenu.build(early, last).highlighted(MediaKind.VIDEO))
        val after = FormatMenu.build(info(listOf(v(1080), v(720), v(480))), last, shown = early)
        assertNull(after.highlighted(MediaKind.VIDEO))
        assertEquals(FormatChoice.Video(720, 30, false), after.late.single { it.highlighted }.choice)
    }

    @Test fun `sizes come from the full list, a row it lacks stays`() {
        val early = info(listOf(v(1080), v(480)))
        val menu = FormatMenu.build(info(listOf(VideoOption(1080, 30, false, 7))), Settings(), shown = early)
        assertEquals(listOf(7L, 480_000L), menu.sections.first().rows.map { it.estimatedBytes })
    }
}
