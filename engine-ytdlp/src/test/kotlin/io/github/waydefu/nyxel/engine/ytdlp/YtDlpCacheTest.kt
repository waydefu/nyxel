package io.github.waydefu.nyxel.engine.ytdlp

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class YtDlpCacheTest {
    @Test fun ensuresPluginFileWithExpectedStructure(@TempDir dir: File) {
        val pluginDir = File(dir, "plugins")
        YtDlpPlayerCache.ensurePlugin(pluginDir)
        val py = File(pluginDir, "nyxel_ejs_cache/yt_dlp_plugins/extractor/nyxel_ejs_cache.py")
        assertTrue(py.isFile)
        val text = py.readText()
        assertTrue("_ENABLE_PREPROCESSED_PLAYER_CACHE" in text)
        assertTrue("try:" in text && "except Exception:" in text)

        // Idempotent: rewriting stale content restores it.
        py.writeText("corrupt")
        YtDlpPlayerCache.ensurePlugin(pluginDir)
        assertEquals(text, py.readText())
    }

    @Test fun prunesExpiredAndExcessPlayerCacheFiles(@TempDir dir: File) {
        val cs = File(dir, "challenge-solver").apply { mkdirs() }
        val dayMs = 24L * 60 * 60 * 1000
        val now = 100L * dayMs

        val expired = File(cs, "player-old.json").apply { writeText("old"); setLastModified(now - 8 * dayMs) }
        val p1 = File(cs, "player-1.json").apply { writeText("1"); setLastModified(now - 4 * dayMs) }
        val p2 = File(cs, "player-2.json").apply { writeText("2"); setLastModified(now - 3 * dayMs) }
        val p3 = File(cs, "player-3.json").apply { writeText("3"); setLastModified(now - 2 * dayMs) }
        val p4 = File(cs, "player-4.json").apply { writeText("4"); setLastModified(now - 1 * dayMs) }
        val p5 = File(cs, "player-5.json").apply { writeText("5"); setLastModified(now) }
        val nestedDir = File(cs, "subdir").apply { mkdirs(); setLastModified(now - 8 * dayMs) }

        YtDlpPlayerCache.prune(dir, now = now, maxFiles = 4, maxAgeMs = 7 * dayMs)

        assertFalse(expired.exists())
        assertFalse(p1.exists())
        assertTrue(p2.exists())
        assertTrue(p3.exists())
        assertTrue(p4.exists())
        assertTrue(p5.exists())
        assertTrue(nestedDir.isDirectory)
    }

    @Test fun prunesOnlyOldLeftoverScripts(@TempDir dir: File) {
        val minute = 60_000L
        val now = 1_000 * minute
        fun file(name: String, age: Long) = File(dir, name).apply { writeText("x"); setLastModified(now - age * minute) }
        val leftover = file("tmpza9jkbk9.js", 11)
        val inUse = file("tmp_b3kq0x1.js", 1)
        val others = listOf(file("tmpza9jkbk9.json", 11), file("notes.js", 11), File(dir, "tmpdir.js").apply { mkdirs(); setLastModified(0) })

        YtDlpPlayerCache.pruneScripts(dir, now)

        assertFalse(leftover.exists())
        assertTrue(inUse.exists() && others.all { it.exists() })
    }
}
