package io.github.waydefu.nyxel.feature.share

import androidx.annotation.StringRes
import io.github.waydefu.nyxel.core.AudioPreset
import io.github.waydefu.nyxel.core.FormatChoice
import java.util.Locale

/** "1080p"; the 60 and HDR badges are drawn separately from the same choice. */
fun FormatChoice.Video.label(): String = "${height}p"

@StringRes
fun AudioPreset.labelRes(): Int = when (this) {
    AudioPreset.BEST_OPUS -> R.string.share_audio_best
    AudioPreset.M4A_AAC -> R.string.share_audio_m4a
    AudioPreset.MP3_320 -> R.string.share_audio_mp3_320
    AudioPreset.MP3_128 -> R.string.share_audio_mp3_128
}

/** Binary units: "1.2 GB", "268 MB", "512 KB"; "—" when the source gave no size. */
fun formatBytes(bytes: Long?): String {
    if (bytes == null || bytes < 0) return "—"
    val kb = 1024.0
    return when {
        bytes >= kb * kb * kb -> String.format(Locale.ROOT, "%.1f GB", bytes / (kb * kb * kb))
        bytes >= kb * kb -> String.format(Locale.ROOT, "%.0f MB", bytes / (kb * kb))
        else -> String.format(Locale.ROOT, "%.0f KB", bytes / kb)
    }
}

/** Tile headline: "1080" (the "p" goes to the detail line). */
fun FormatChoice.Video.mainLabel(): String = height.toString()

/** Spoken form for the content description, e.g. "1080p 60fps HDR". */
fun FormatChoice.Video.spokenLabel(): String =
    label() + (if (fps >= 60) " ${fps}fps" else "") + (if (hdr) " HDR" else "")

@StringRes
fun AudioPreset.mainRes(): Int = when (this) {
    AudioPreset.BEST_OPUS -> R.string.share_tile_opus
    AudioPreset.M4A_AAC -> R.string.share_tile_m4a
    AudioPreset.MP3_320 -> R.string.share_tile_320
    AudioPreset.MP3_128 -> R.string.share_tile_128
}

@StringRes
fun AudioPreset.detailRes(): Int = when (this) {
    AudioPreset.BEST_OPUS -> R.string.share_detail_opus
    AudioPreset.M4A_AAC -> R.string.share_detail_aac
    AudioPreset.MP3_320, AudioPreset.MP3_128 -> R.string.share_detail_mp3
}

/** "1080p 60fps，約 268 MB，上次使用"; the texts arrive already translated. */
fun tileDescription(name: String, sizeText: String, lastUsedText: String?): String =
    listOfNotNull(name, sizeText, lastUsedText).joinToString("，")
