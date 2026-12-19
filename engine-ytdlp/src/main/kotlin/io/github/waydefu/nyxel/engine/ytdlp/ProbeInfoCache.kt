package io.github.waydefu.nyxel.engine.ytdlp

import io.github.waydefu.nyxel.core.AuthContext
import io.github.waydefu.nyxel.core.SourceUrl
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * Short-lived cache of raw `yt-dlp -J` JSON payloads so a download immediately following a probe can reuse
 * `--load-info-json` without re-extracting the page or re-running QuickJS.
 *
 * File names are SHA-256 digests of the URL + auth context so raw URLs never appear in filenames. Because Nyxel runs
 * no background keep-alive timer (SPEC §10), [ttlMs] bounds reuse and expired files are pruned on every cache
 * operation and on app start via [pruneExpired].
 */
internal class ProbeInfoCache(
    private val dir: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val maxBytes: Int = DEFAULT_MAX_BYTES,
) {
    private val lock = Any()

    fun get(url: SourceUrl, auth: AuthContext): File? = synchronized(lock) {
        val now = clock()
        prune(now)
        val target = fileFor(url, auth)
        if (!target.isFile) return null
        if (target.length() <= 0L || now - target.lastModified() > ttlMs) {
            target.delete()
            return null
        }
        target
    }

    fun put(url: SourceUrl, auth: AuthContext, rawJson: String) {
        val bytes = rawJson.toByteArray(Charsets.UTF_8)
        synchronized(lock) {
            val now = clock()
            val target = fileFor(url, auth)
            if (bytes.isEmpty() || bytes.size > maxBytes) {
                target.delete()
                prune(now)
                return
            }
            runCatching {
                dir.mkdirs()
                val tmp = File(dir, "${target.nameWithoutExtension}.$now.tmp")
                try {
                    tmp.writeBytes(bytes)
                    if (!tmp.renameTo(target)) {
                        target.writeBytes(bytes)
                    }
                } finally {
                    tmp.delete()
                }
                target.setLastModified(now)
                prune(now)
            }
        }
    }

    fun invalidate(url: SourceUrl, auth: AuthContext) {
        synchronized(lock) {
            fileFor(url, auth).delete()
            prune(clock())
        }
    }

    fun pruneExpired() {
        synchronized(lock) {
            prune(clock())
        }
    }

    private fun prune(now: Long) {
        val all = dir.listFiles().orEmpty()
        all.filter { it.name.endsWith(".tmp") && now - it.lastModified() > TMP_STALE_MS }.forEach { it.delete() }
        val jsonFiles = all.filter { it.isFile && it.name.endsWith(".json") }
        val fresh = mutableListOf<File>()
        for (f in jsonFiles) {
            if (now - f.lastModified() > ttlMs) f.delete() else fresh += f
        }
        if (fresh.size > maxEntries) {
            fresh.sortedBy { it.lastModified() }.take(fresh.size - maxEntries).forEach { it.delete() }
        }
    }

    private fun fileFor(url: SourceUrl, auth: AuthContext): File = File(dir, "${digest(url, auth)}.json")

    private fun digest(url: SourceUrl, auth: AuthContext): String {
        val authPart = when (auth) {
            AuthContext.None -> "none"
            // Phase 3 cookie login: if accounts switch at the same path, include file mtime/version in the key.
            is AuthContext.CookieFile -> "cookie:${auth.path}"
        }
        val hash = MessageDigest.getInstance("SHA-256").digest("${url.value}\n$authPart".toByteArray(Charsets.UTF_8))
        return hash.joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    companion object {
        const val DEFAULT_TTL_MS = 10L * 60 * 1000
        const val DEFAULT_MAX_ENTRIES = 20
        const val DEFAULT_MAX_BYTES = 4 * 1024 * 1024
        private const val TMP_STALE_MS = 60_000L
    }
}
