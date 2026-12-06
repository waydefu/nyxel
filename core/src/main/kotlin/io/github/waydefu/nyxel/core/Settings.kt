package io.github.waydefu.nyxel.core

enum class MediaKind { VIDEO, AUDIO }

/** User preferences (docs/ARCHITECTURE.md §3). Phase 1 only remembers the last choice; later phases add fields. */
data class Settings(
    val lastKind: MediaKind? = null,
    val lastVideo: FormatChoice.Video? = null,
    val lastAudio: AudioPreset? = null,
)
