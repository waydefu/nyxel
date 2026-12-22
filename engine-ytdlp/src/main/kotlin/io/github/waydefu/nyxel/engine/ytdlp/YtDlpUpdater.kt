package io.github.waydefu.nyxel.engine.ytdlp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest

/**
 * Installs the yt-dlp the maintainer has released, and only that one (SPEC §7). `.github/workflows/yt-dlp.yml` puts the
 * file and `latest.json` (`{"version": …, "sha256": …}`) on this repository's `yt-dlp` release.
 *
 * The library's own updater is not used: it has no checksum, and it deletes the working copy before the new one is in place.
 *
 * @param binary where youtubedl-android runs yt-dlp from
 */
internal class YtDlpUpdater(private val binary: File, private val open: (url: String) -> InputStream = ::openHttps) {
    /**
     * Installs the released version unless it is [current]. An older one is installed too: that is how a bad release is
     * taken back. [runVersion] runs the installed file; when that does not report the released version, the old file returns.
     *
     * @return true when another version was installed
     */
    suspend fun update(current: String?, runVersion: suspend () -> String): Boolean {
        val released = parse(open("$BASE/latest.json").use { it.readBytes() }.decodeToString())
        if (released.version == current) return false
        // Next to the target, so that the renames below stay on one file system.
        val fresh = File(binary.path + ".new")
        val old = File(binary.path + ".old")
        try {
            val sha256 = download("$BASE/yt-dlp-${released.version}", fresh)
            if (sha256 != released.sha256) throw IOException("yt-dlp ${released.version}: checksum mismatch")
            old.delete()
            if (binary.exists()) move(binary, old)
            var works = false
            try {
                move(fresh, binary)
                works = runVersion() == released.version
            } finally {
                if (!works && old.exists()) move(old, binary)
            }
            check(works) { "yt-dlp ${released.version} does not run" }
        } finally {
            fresh.delete()
            old.delete()
        }
        return true
    }

    private fun download(url: String, to: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        DigestInputStream(open(url), digest).use { input -> to.outputStream().use { input.copyTo(it) } }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Replaces [to], unlike a copy never leaving half a file there. */
    private fun move(from: File, to: File) {
        if (!from.renameTo(to)) throw IllegalStateException("cannot move ${from.name} to ${to.name}")
    }

    internal data class Released(val version: String, val sha256: String)

    internal companion object {
        const val BASE = "https://github.com/waydefu/nyxel/releases/download/yt-dlp"
        private val VERSION = Regex("""\d{4}\.\d{2}\.\d{2}(\.\d+)?""")
        private val SHA256 = Regex("[0-9a-f]{64}")

        /** The version becomes part of a URL, so nothing but a version gets through. */
        fun parse(json: String): Released {
            val o = Json.parseToJsonElement(json).jsonObject
            val released = Released(o.getValue("version").jsonPrimitive.content, o.getValue("sha256").jsonPrimitive.content)
            require(VERSION.matches(released.version) && SHA256.matches(released.sha256)) { "bad latest.json" }
            return released
        }

        private fun openHttps(url: String): InputStream =
            URL(url).openConnection().apply { connectTimeout = 10_000; readTimeout = 30_000 }.getInputStream()
    }
}
