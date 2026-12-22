package io.github.waydefu.nyxel.engine.ytdlp

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest

class YtDlpUpdaterTest {
    @TempDir lateinit var dir: File
    private val binary get() = File(dir, "yt-dlp")
    private val base = "https://github.com/waydefu/nyxel/releases/download/yt-dlp"
    private val opened = mutableListOf<String>()

    @BeforeEach fun installed() = binary.writeText("old")

    private fun sha(text: String) =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun updater(version: String = "2026.12.12", content: String = "new", sha256: String = sha(content)): YtDlpUpdater {
        val files = mapOf(
            "$base/latest.json" to """{"version": "$version", "sha256": "$sha256"}""",
            "$base/yt-dlp-$version" to content,
        )
        return YtDlpUpdater(binary) { url ->
            opened += url
            (files[url] ?: throw FileNotFoundException(url)).byteInputStream()
        }
    }

    private suspend inline fun <reified T : Throwable> assertFails(block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            assertTrue(e is T, "expected ${T::class.simpleName}, got $e")
            return
        }
        fail<Unit>("no ${T::class.simpleName}")
    }

    private fun assertOldVersionKept() {
        assertEquals("old", binary.readText())
        assertEquals(listOf("yt-dlp"), dir.list()!!.toList())
    }

    @Test fun `installs the released version and leaves nothing else behind`() = runTest {
        assertTrue(updater().update("2025.11.12") { "2026.12.12" })
        assertEquals("new", binary.readText())
        assertEquals(listOf("yt-dlp"), dir.list()!!.toList())
    }

    @Test fun `the same version is not downloaded again`() = runTest {
        assertFalse(updater().update("2026.12.12") { fail("must not run") })
        assertEquals(listOf("$base/latest.json"), opened)
        assertOldVersionKept()
    }

    @Test fun `an older released version replaces a newer one`() = runTest {
        assertTrue(updater(version = "2026.12.06").update("2026.12.12") { "2026.12.06" })
        assertEquals("new", binary.readText())
    }

    @Test fun `a wrong checksum keeps the old version`() = runTest {
        assertFails<IOException> { updater(sha256 = sha("other")).update("2025.11.12") { fail("must not run") } }
        assertOldVersionKept()
    }

    @Test fun `a version that does not run is taken back`() = runTest {
        assertFails<IllegalStateException> { updater().update("2025.11.12") { throw IllegalStateException("exit 1") } }
        assertOldVersionKept()
        assertFails<IllegalStateException> { updater().update("2025.11.12") { "something else" } }
        assertOldVersionKept()
    }

    @Test fun `nothing released yet is a network failure and changes nothing`() = runTest {
        val empty = YtDlpUpdater(binary) { throw FileNotFoundException(it) }
        assertFails<IOException> { empty.update("2025.11.12") { fail("must not run") } }
        assertOldVersionKept()
    }

    @Test fun `only a plain version can become part of the address`() = runTest {
        for (v in listOf("../../evil", "2026.12.12/../x", "", "latest")) {
            assertFails<IllegalArgumentException> { updater(version = v).update("2025.11.12") { v } }
        }
        assertOldVersionKept()
    }
}
