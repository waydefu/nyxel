package io.github.waydefu.nyxel.engine.ytdlp

import io.github.waydefu.nyxel.core.AudioPreset
import io.github.waydefu.nyxel.core.AuthContext
import io.github.waydefu.nyxel.core.DownloadRequest
import io.github.waydefu.nyxel.core.FormatChoice
import io.github.waydefu.nyxel.core.SourceUrl
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class YtDlpArgsTest {
    private val url = SourceUrl.parse("https://www.youtube.com/watch?v=abc")!!
    private val dir = File("/tmp/work")
    private fun args(c: FormatChoice, auth: AuthContext = AuthContext.None) = YtDlpArgs.buildArgs(DownloadRequest(url, c, auth), dir)
    private fun List<String>.after(flag: String) = this[indexOf(flag) + 1]

    @Test fun probe() {
        assertEquals(listOf("-J", "--no-playlist", url.value), YtDlpArgs.probeArgs(url, AuthContext.None))
        assertEquals(
            listOf("-J", "--no-playlist", "--cookies", "/c.txt", url.value),
            YtDlpArgs.probeArgs(url, AuthContext.CookieFile("/c.txt")),
        )
    }

    @Test fun downloadWithInfoJsonReplacesUrl() {
        val info = File("/tmp/cache/abc.json")
        val a = YtDlpArgs.buildArgs(DownloadRequest(url, FormatChoice.Audio(AudioPreset.BEST_OPUS)), dir, info)
        assertEquals(listOf("--load-info-json", info.absolutePath), a.takeLast(2))
        assertTrue("--abort-on-unavailable-fragments" in a)
        assertTrue(url.value !in a)
    }

    @Test fun commonPart() {
        val a = args(FormatChoice.Audio(AudioPreset.MP3_128))
        assertEquals(url.value, a.last())
        assertEquals("/tmp/work", a.after("-P"))
        assertEquals("%(id)s.%(ext)s", a.after("-o"))
        val prints = a.indices.filter { a[it] == "--print" }.map { a[it + 1] }
        assertTrue(prints[0].startsWith("before_dl:[nyxel-plan] "))
        assertEquals("after_move:filepath", prints[1])
        assertTrue(a.after("--progress-template").startsWith("download:[nyxel] "))
        assertTrue("--abort-on-unavailable-fragments" in a) // without it yt-dlp saves a video with holes and exits 0
        assertFalse("--concurrent-fragments" in a || "-N" in a) // see YtDlpArgs: resuming would lose a fragment
        assertTrue("--newline" in a && "--no-playlist" in a && "--no-mtime" in a)
    }

    @Test fun cookiesBeforeUrl() {
        val a = args(FormatChoice.Audio(AudioPreset.BEST_OPUS), AuthContext.CookieFile("/c.txt"))
        assertEquals(listOf("--cookies", "/c.txt", url.value), a.takeLast(3))
    }

    @Test fun audioPresets() {
        fun tail(p: AudioPreset) = args(FormatChoice.Audio(p)).dropLast(1).takeLast(when (p) { AudioPreset.MP3_320, AudioPreset.MP3_128 -> 7; else -> 5 })
        assertEquals(listOf("-f", "ba[acodec^=opus]/ba/b", "-x", "--audio-format", "opus"), tail(AudioPreset.BEST_OPUS))
        assertEquals(listOf("-f", "ba[ext=m4a]/ba/b", "-x", "--audio-format", "m4a"), tail(AudioPreset.M4A_AAC))
        assertEquals(listOf("-f", "ba/b", "-x", "--audio-format", "mp3", "--audio-quality", "320K"), tail(AudioPreset.MP3_320))
        assertEquals(listOf("-f", "ba/b", "-x", "--audio-format", "mp3", "--audio-quality", "128K"), tail(AudioPreset.MP3_128))
    }

    @Test fun video1080Sdr60() {
        val a = args(FormatChoice.Video(1080, 60, false))
        val s = "[height=1080][fps>30][dynamic_range=?SDR]"
        assertEquals("bv*$s[vcodec^=avc1]+ba[ext=m4a]/bv*$s+ba/b$s", a.after("-f"))
        assertEquals("mp4", a.after("--merge-output-format"))
    }

    @Test fun video30AllowsUnknownFpsAndHdrFilter() {
        val a = args(FormatChoice.Video(720, 30, true)).after("-f")
        assertTrue("[fps<=?30]" in a && "[dynamic_range!=SDR]" in a && "[height=720]" in a)
    }

    @Test fun video1440KeepsSourceCodecs() {
        val a = args(FormatChoice.Video(2160, 60, false))
        val s = "[height=2160][fps>30][dynamic_range=?SDR]"
        assertEquals("bv*$s+ba/b$s", a.after("-f"))
        assertEquals("webm/mkv", a.after("--merge-output-format"))
    }

    @Test fun quickProbeIsForYouTubeWithoutLogin() {
        fun quick(u: String, auth: AuthContext = AuthContext.None) = YtDlpArgs.quickProbeArgs(SourceUrl.parse(u)!!, auth)
        val expected = listOf("--extractor-args", "youtube:player_client=visionos", "-J", "--no-playlist")
        for (u in listOf(url.value, "https://youtu.be/abc?si=x", "https://m.youtube.com/watch?v=abc", "https://YouTube.com/shorts/abc")) {
            assertEquals(expected + u, quick(u))
        }
        for (u in listOf("https://vimeo.com/1", "https://youtube.com.example.org/watch?v=abc", "https://music.youtube.com/watch?v=abc")) {
            assertEquals(null, quick(u))
        }
        assertEquals(null, quick(url.value, AuthContext.CookieFile("/c.txt")))
    }
}
