package io.github.waydefu.nyxel.engine.ytdlp

import java.io.File

/** Remembers the version of the yt-dlp in [binary], because asking yt-dlp itself takes about a second. */
internal class YtDlpVersionNote(private val binary: File, private val note: File) {
    /** Null when the version was never read, or when [binary] is another file since then. */
    fun read(): String? = runCatching { note.readLines() }.getOrNull()
        ?.takeIf { it.size == 2 && it[0] == stamp() }?.get(1)

    /** Runs [ask] and keeps the answer for the file that was there before it ran. */
    suspend fun refresh(ask: suspend () -> String): String {
        val before = stamp()
        val version = ask()
        runCatching { note.writeText("$before\n$version") }
        return version
    }

    private fun stamp() = "${binary.length()} ${binary.lastModified()}"
}
