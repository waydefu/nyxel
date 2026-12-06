package io.github.waydefu.nyxel.feature.share

import io.github.waydefu.nyxel.core.FormatChoice
import io.github.waydefu.nyxel.core.MediaInfo
import io.github.waydefu.nyxel.core.MediaKind
import io.github.waydefu.nyxel.core.Settings
import io.github.waydefu.nyxel.core.VideoOption

/** The format sheet's content (docs/SPEC.md §3). Pure, so every rule is a JVM test. */
data class FormatMenu(val sections: List<Section>) {
    data class Section(val kind: MediaKind, val rows: List<Row>)
    data class Row(val choice: FormatChoice, val estimatedBytes: Long?, val highlighted: Boolean)

    companion object {
        /** Heights below this are listed only when the source has nothing at or above it. */
        private const val MIN_HEIGHT = 360

        fun build(info: MediaInfo, settings: Settings): FormatMenu {
            val tall = info.video.filter { it.height >= MIN_HEIGHT }
            val videos = (tall.ifEmpty { info.video }).sortedWith(
                compareByDescending<VideoOption> { it.height }
                    .thenByDescending { it.fps }.thenByDescending { it.hdr },
            )
            val pick = settings.lastVideo?.let { last -> videos.firstOrNull { !it.choice().isAbove(last) } }
            val video = Section(
                MediaKind.VIDEO,
                videos.map { Row(it.choice(), it.estimatedBytes, highlighted = it === pick) },
            )
            val audio = Section(
                MediaKind.AUDIO,
                info.audio.sortedBy { it.preset.ordinal }.map {
                    Row(FormatChoice.Audio(it.preset), it.estimatedBytes, highlighted = it.preset == settings.lastAudio)
                },
            )
            val ordered = if (settings.lastKind == MediaKind.AUDIO) listOf(audio, video) else listOf(video, audio)
            return FormatMenu(ordered.filter { it.rows.isNotEmpty() })
        }

        private fun VideoOption.choice() = FormatChoice.Video(height, fps, hdr)

        /** Order used for "never pick higher than last time": height, then fps, then HDR. */
        private fun FormatChoice.Video.isAbove(other: FormatChoice.Video): Boolean =
            compareValuesBy(this, other, { it.height }, { it.fps }, { it.hdr }) > 0
    }
}
