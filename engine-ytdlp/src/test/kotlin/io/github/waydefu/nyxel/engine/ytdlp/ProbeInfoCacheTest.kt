package io.github.waydefu.nyxel.engine.ytdlp

import io.github.waydefu.nyxel.core.AuthContext
import io.github.waydefu.nyxel.core.SourceUrl
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ProbeInfoCacheTest {
    private val urlA = SourceUrl.parse("https://www.youtube.com/watch?v=aaa")!!
    private val urlB = SourceUrl.parse("https://www.youtube.com/watch?v=bbb")!!
    private val urlC = SourceUrl.parse("https://www.youtube.com/watch?v=ccc")!!

    @Test fun putGetAndInvalidate(@TempDir dir: File) {
        var now = 1_000L
        val cache = ProbeInfoCache(dir, clock = { now }, ttlMs = 60_000L)
        assertNull(cache.get(urlA, AuthContext.None))

        cache.put(urlA, AuthContext.None, """{"id":"aaa"}""")
        val f = cache.get(urlA, AuthContext.None)
        assertNotNull(f)
        assertEquals("""{"id":"aaa"}""", f!!.readText())
        assertFalse(f.name.contains("youtube") || f.name.contains("aaa"))

        // Auth contexts are isolated.
        assertNull(cache.get(urlA, AuthContext.CookieFile("/tmp/cookies.txt")))

        cache.invalidate(urlA, AuthContext.None)
        assertNull(cache.get(urlA, AuthContext.None))
    }

    @Test fun expiredEntryIsRemoved(@TempDir dir: File) {
        var now = 10_000L
        val cache = ProbeInfoCache(dir, clock = { now }, ttlMs = 5_000L)
        cache.put(urlA, AuthContext.None, """{"id":"aaa"}""")
        val f = cache.get(urlA, AuthContext.None)!!

        now = 15_001L
        assertNull(cache.get(urlA, AuthContext.None))
        assertFalse(f.exists())
    }

    @Test fun unrelatedLookupPrunesExpiredEntry(@TempDir dir: File) {
        var now = 10_000L
        val cache = ProbeInfoCache(dir, clock = { now }, ttlMs = 5_000L)
        cache.put(urlA, AuthContext.None, """{"id":"aaa","webpage_url":"https://www.youtube.com/watch?v=aaa"}""")
        val fileA = cache.get(urlA, AuthContext.None)!!

        now = 15_001L
        assertNull(cache.get(urlB, AuthContext.None))
        assertFalse(fileA.exists())
    }

    @Test fun pruneExpiredRemovesIdleFiles(@TempDir dir: File) {
        var now = 10_000L
        val cache = ProbeInfoCache(dir, clock = { now }, ttlMs = 5_000L)
        cache.put(urlA, AuthContext.None, """{"id":"aaa"}""")
        val fileA = cache.get(urlA, AuthContext.None)!!

        now = 15_001L
        cache.pruneExpired()
        assertFalse(fileA.exists())
    }

    @Test fun evictsOldestAboveMaxEntries(@TempDir dir: File) {
        var now = 1_000L
        val cache = ProbeInfoCache(dir, clock = { now }, ttlMs = 60_000L, maxEntries = 2)
        cache.put(urlA, AuthContext.None, """{"id":"a"}""")
        now = 2_000L
        cache.put(urlB, AuthContext.None, """{"id":"b"}""")
        now = 3_000L
        cache.put(urlC, AuthContext.None, """{"id":"c"}""")

        assertNull(cache.get(urlA, AuthContext.None))
        assertNotNull(cache.get(urlB, AuthContext.None))
        assertNotNull(cache.get(urlC, AuthContext.None))
    }

    @Test fun ignoresOversizedPayload(@TempDir dir: File) {
        val cache = ProbeInfoCache(dir, maxBytes = 16)
        cache.put(urlA, AuthContext.None, "x".repeat(32))
        assertNull(cache.get(urlA, AuthContext.None))
    }

    @Test fun invalidateAndEmptyPutPruneExpiredAndStaleTmp(@TempDir dir: File) {
        var now = 10_000L
        val cache = ProbeInfoCache(dir, clock = { now }, ttlMs = 5_000L)
        cache.put(urlA, AuthContext.None, """{"id":"aaa"}""")
        cache.put(urlB, AuthContext.None, """{"id":"bbb"}""")
        val fileA = cache.get(urlA, AuthContext.None)!!
        val fileB = cache.get(urlB, AuthContext.None)!!
        val staleTmp = File(dir, "stale.tmp").apply { writeText("tmp"); setLastModified(now) }

        now = 71_000L
        cache.invalidate(urlC, AuthContext.None)
        assertFalse(fileA.exists())
        assertFalse(fileB.exists())
        assertFalse(staleTmp.exists())

        cache.put(urlA, AuthContext.None, """{"id":"aaa"}""")
        assertNotNull(cache.get(urlA, AuthContext.None))
        cache.put(urlB, AuthContext.None, """{"id":"bbb"}""")
        val oldB = cache.get(urlB, AuthContext.None)!!
        now = 77_000L
        cache.put(urlA, AuthContext.None, "")
        assertNull(cache.get(urlA, AuthContext.None))
        assertFalse(oldB.exists())
    }
}
