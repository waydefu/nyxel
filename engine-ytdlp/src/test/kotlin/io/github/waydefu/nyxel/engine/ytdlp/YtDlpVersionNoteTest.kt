package io.github.waydefu.nyxel.engine.ytdlp

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class YtDlpVersionNoteTest {
    @TempDir lateinit var dir: File

    @Test fun `the version is known until the file is replaced`() = runBlocking {
        val binary = File(dir, "yt-dlp").apply { writeText("old") }
        val note = YtDlpVersionNote(binary, File(dir, "note"))
        assertNull(note.read())
        assertEquals("2025.11.12", note.refresh { "2025.11.12" })
        assertEquals("2025.11.12", YtDlpVersionNote(binary, File(dir, "note")).read())
        binary.writeText("newer")
        assertNull(note.read())
    }

    @Test fun `a file replaced while it was asked is not noted`() = runBlocking {
        val binary = File(dir, "yt-dlp").apply { writeText("old") }
        val note = YtDlpVersionNote(binary, File(dir, "note"))
        note.refresh { binary.writeText("newer"); "2025.11.12" }
        assertNull(note.read())
    }

    @Test fun `an update that is taken back does not leave the new version on the old file`() = runBlocking {
        val binary = File(dir, "yt-dlp").apply { writeText("old"); setLastModified(1_000_000) }
        val note = YtDlpVersionNote(binary, File(dir, "note"))
        note.refresh { binary.writeText("newer"); "2026.12.12" }
        binary.writeText("old")
        binary.setLastModified(1_000_000)
        assertNull(note.read())
    }
}
