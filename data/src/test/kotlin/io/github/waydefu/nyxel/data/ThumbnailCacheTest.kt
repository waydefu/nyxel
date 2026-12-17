package io.github.waydefu.nyxel.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ThumbnailCacheTest {
    @Test fun `only https is fetched`() {
        assertTrue(ThumbnailCache.accepts("https://i.ytimg.com/vi/abc/maxresdefault.webp"))
        assertFalse(ThumbnailCache.accepts("http://i.ytimg.com/vi/abc/hq.jpg"))
        assertFalse(ThumbnailCache.accepts("file:///data/data/x"))
        assertFalse(ThumbnailCache.accepts("content://media/external/1"))
        assertFalse(ThumbnailCache.accepts("https://" + "a".repeat(2050)))
    }

    @Test fun `file name is a stable hash without the url`() {
        val a = ThumbnailCache.fileName("https://i.ytimg.com/vi/abc/hq.jpg")
        assertEquals(a, ThumbnailCache.fileName("https://i.ytimg.com/vi/abc/hq.jpg"))
        assertNotEquals(a, ThumbnailCache.fileName("https://i.ytimg.com/vi/abd/hq.jpg"))
        assertTrue(a.matches(Regex("[0-9a-f]{64}\\.img")))
    }

    @Test fun `prunes the oldest down to the keep size`() {
        assertEquals(emptyList<String>(), ThumbnailCache.expired((1..300).map { "f$it" to it.toLong() }))
        val files = (1..301).map { "f$it" to (1000L - it) } // f301 is the oldest
        val gone = ThumbnailCache.expired(files)
        assertEquals(101, gone.size)
        assertEquals("f301", gone.first())
        assertFalse("f1" in gone)
    }
}
