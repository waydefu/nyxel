package io.github.waydefu.nyxel.feature.share

import io.github.waydefu.nyxel.core.FormatChoice
import io.github.waydefu.nyxel.core.MediaInfo
import io.github.waydefu.nyxel.core.MediaKind
import io.github.waydefu.nyxel.core.Settings
import io.github.waydefu.nyxel.core.VideoOption

/**
 * The format sheet's content (docs/SPEC.md §3). Pure, so every rule is a JVM test. [late] holds the formats that were found
 * after the menu was already on screen: they get their own place at the end, because a tile that moves gets hit by mistake.
 */
data class FormatMenu(val sections: List<Section>, val late: List<Row> = emptyList()) {
    data class Section(val kind: MediaKind, val rows: List<Row>)
    data class Row(val choice: FormatChoice, val estimatedBytes: Long?, val highlighted: Boolean)

    companion object {
        /** Heights below this are listed only when the source has nothing at or above it. */
        private const val MIN_HEIGHT = 360

        /** [shown] is the shorter list that is already on screen, if any: its rows stay where they are. */
        fun build(info: MediaInfo, settings: Settings, shown: MediaInfo = info): FormatMenu {
            val videos = shown.listedVideos()
            val lateVideos = info.listedVideos() - videos.toSet()
            val audios = shown.listedAudios()
            val lateAudios = info.listedAudios() - audios.toSet()
            // Both choices are remembered, but only the one used last is marked. The order never changes: a tile that
            // moves gets hit by mistake.
            val lastVideo = settings.lastVideo?.takeIf { settings.lastKind != MediaKind.AUDIO }
            val lastAudio = settings.lastAudio?.takeIf { settings.lastKind != MediaKind.VIDEO }
            val pick = lastVideo?.let { last ->
                (videos + lateVideos).sortedWith(HIGHEST_FIRST).firstOrNull { HIGHEST_FIRST.compare(it, last) >= 0 }
            }
            // The full list is what the download uses, so its sizes win.
            val sizes = shown.sizes() + info.sizes().filterValues { it != null }
            fun row(c: FormatChoice) = Row(
                c, sizes[c],
                highlighted = when (c) {
                    is FormatChoice.Video -> c == pick
                    is FormatChoice.Audio -> c.preset == lastAudio
                },
            )
            val sections = listOf(Section(MediaKind.VIDEO, videos.map(::row)), Section(MediaKind.AUDIO, audios.map(::row)))
            return FormatMenu(sections.filter { it.rows.isNotEmpty() }, (lateVideos + lateAudios).map(::row))
        }

        private fun MediaInfo.listedVideos(): List<FormatChoice.Video> =
            (video.filter { it.height >= MIN_HEIGHT }.ifEmpty { video }).map { it.choice() }.sortedWith(HIGHEST_FIRST)

        private fun MediaInfo.listedAudios(): List<FormatChoice.Audio> =
            audio.sortedBy { it.preset.ordinal }.map { FormatChoice.Audio(it.preset) }

        private fun MediaInfo.sizes(): Map<FormatChoice, Long?> =
            video.associate { it.choice() to it.estimatedBytes } +
                audio.associate { FormatChoice.Audio(it.preset) to it.estimatedBytes }

        private fun VideoOption.choice() = FormatChoice.Video(height, fps, hdr)

        /** Height, then fps, then HDR: the order of the tiles, and what "never pick higher than last time" means. */
        private val HIGHEST_FIRST =
            compareByDescending<FormatChoice.Video> { it.height }.thenByDescending { it.fps }.thenByDescending { it.hdr }
    }
}
