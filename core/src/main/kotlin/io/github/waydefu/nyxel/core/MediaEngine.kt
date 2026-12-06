package io.github.waydefu.nyxel.core

/**
 * The only interface that reaches yt-dlp. Phase 1 starts with engine self-management (version, update);
 * probe() and download() are added next (docs/ARCHITECTURE.md §3).
 */
interface MediaEngine {
    /** Version reported by actually running the engine, so a broken Python/yt-dlp fails here. */
    suspend fun version(): Outcome<String>

    /** Updates yt-dlp from its official release channel, then runs it again to prove the new version works. */
    suspend fun update(): Outcome<EngineUpdate>
}

data class EngineUpdate(val from: String?, val to: String, val changed: Boolean)
