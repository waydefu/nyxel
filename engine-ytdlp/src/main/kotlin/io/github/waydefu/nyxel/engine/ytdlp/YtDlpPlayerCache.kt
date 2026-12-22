package io.github.waydefu.nyxel.engine.ytdlp

import java.io.File

/**
 * Enables yt-dlp's built-in preprocessed YouTube player cache via a tiny extractor plugin and rotates the generated
 * `challenge-solver` cache files so disk usage stays bounded.
 *
 * Upstream keeps `_ENABLE_PREPROCESSED_PLAYER_CACHE = False` solely because yt-dlp does not rotate the ~5 MB player
 * JSON files. With rotation here, warm QuickJS challenge solving drops from ~12-16 s to ~1.2 s without dropping any
 * formats or patching the self-updated yt-dlp archive.
 */
internal object YtDlpPlayerCache {
    const val DEFAULT_MAX_FILES = 4
    const val DEFAULT_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
    private const val CHALLENGE_SOLVER_DIR = "challenge-solver"
    private const val PLUGIN_REL_PATH = "nyxel_ejs_cache/yt_dlp_plugins/extractor/nyxel_ejs_cache.py"
    private const val SCRIPT_MAX_AGE_MS = 10L * 60 * 1000
    private val SCRIPT_NAME = Regex("""tmp\w+\.js""") // Python's NamedTemporaryFile(suffix=".js")
    private val pluginLock = Any()

    private val PLUGIN_SOURCE = """
        try:
            from yt_dlp.extractor.youtube.jsc._builtin.ejs import EJSBaseJCP
            if hasattr(EJSBaseJCP, '_ENABLE_PREPROCESSED_PLAYER_CACHE'):
                EJSBaseJCP._ENABLE_PREPROCESSED_PLAYER_CACHE = True
        except Exception:
            pass
    """.trimIndent() + "\n"

    /** Ensures the plugin file exists with the expected contents using atomic replace. Fails soft on error. */
    fun ensurePlugin(pluginDir: File): Boolean = synchronized(pluginLock) {
        runCatching {
            val target = File(pluginDir, PLUGIN_REL_PATH)
            if (target.isFile && target.readText(Charsets.UTF_8) == PLUGIN_SOURCE) return true
            val parent = target.parentFile ?: return false
            parent.mkdirs()
            val tmp = File(parent, ".${target.name}.${System.nanoTime()}.tmp")
            try {
                tmp.writeText(PLUGIN_SOURCE, Charsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    target.writeText(PLUGIN_SOURCE, Charsets.UTF_8)
                }
            } finally {
                tmp.delete()
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Removes the ~5 MB scripts that yt-dlp writes for QuickJS and leaves behind when it is killed halfway, which happens
     * whenever the user picks a format before the full list is there. [maxAgeMs] spares those of a run in progress.
     */
    fun pruneScripts(tmpDir: File, now: Long = System.currentTimeMillis(), maxAgeMs: Long = SCRIPT_MAX_AGE_MS) {
        runCatching {
            tmpDir.listFiles().orEmpty()
                .filter { it.isFile && SCRIPT_NAME.matches(it.name) && now - it.lastModified() > maxAgeMs }
                .forEach { it.delete() }
        }
    }

    /** Removes expired or excess preprocessed player JSON files under `<cacheDir>/challenge-solver`. */
    fun prune(
        cacheDir: File,
        now: Long = System.currentTimeMillis(),
        maxFiles: Int = DEFAULT_MAX_FILES,
        maxAgeMs: Long = DEFAULT_MAX_AGE_MS,
    ) {
        runCatching {
            val csDir = File(cacheDir, CHALLENGE_SOLVER_DIR)
            if (!csDir.isDirectory) return
            val fresh = mutableListOf<File>()
            for (f in csDir.listFiles().orEmpty()) {
                if (!f.isFile) continue
                if (now - f.lastModified() > maxAgeMs) f.delete() else fresh += f
            }
            if (fresh.size > maxFiles) {
                fresh.sortedBy { it.lastModified() }.take(fresh.size - maxFiles).forEach { it.delete() }
            }
        }
    }
}
