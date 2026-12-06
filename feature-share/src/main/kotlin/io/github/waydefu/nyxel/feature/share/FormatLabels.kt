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
