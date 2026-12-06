package io.github.waydefu.nyxel.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FileNamesTest {
    @Test fun `plain title keeps its text`() = assertEquals("Big Buck Bunny.mp4", FileNames.sanitize("Big Buck Bunny", "mp4"))

    @Test fun `illegal characters become full width`() =
        assertEquals("AC／DC：Live？＊＂＜＞｜＼.mp3", FileNames.sanitize("AC/DC:Live?*\"<>|\\", ".mp3"))

    @Test fun `control characters and whitespace runs collapse`() =
        assertEquals("a b c.m4a", FileNames.sanitize(" a\t\nb\u0000  c ", "m4a"))

    @Test fun `leading and trailing dots are removed`() = assertEquals("hidden.webm", FileNames.sanitize("..hidden..", "webm"))

    @Test fun `empty title falls back`() {
        assertEquals("Nyxel.mp4", FileNames.sanitize("   ", "mp4"))
        assertEquals("Nyxel.mp4", FileNames.sanitize("...", "mp4"))
    }

    @Test fun `extension is cleaned`() = assertEquals("x.mp4", FileNames.sanitize("x", "../mp4"))

    @Test fun `long cjk title is cut to 255 bytes without splitting characters`() {
        val name = FileNames.sanitize("夜".repeat(200) + "😀".repeat(10), "mp4")
        val bytes = name.toByteArray().size
        assertTrue(bytes <= 255, "bytes=$bytes")
        assertTrue(name.endsWith(".mp4"))
        assertEquals(name, String(name.toByteArray())) // round-trips, so no broken code point
        assertEquals(83, name.removeSuffix(".mp4").length) // 83 × 3 bytes = 249 ≤ 251
    }

    @Test fun `emoji at the cut is not split`() {
        val name = FileNames.sanitize("a".repeat(249) + "😀", "mp4")
        assertEquals("a".repeat(249) + ".mp4", name)
    }
}
