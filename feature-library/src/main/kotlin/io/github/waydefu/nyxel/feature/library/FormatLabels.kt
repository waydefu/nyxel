package io.github.waydefu.nyxel.feature.library

import io.github.waydefu.nyxel.core.EngineEvent
import io.github.waydefu.nyxel.core.AudioPreset
import io.github.waydefu.nyxel.core.FormatChoice
import java.util.Locale

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var v = bytes / 1024.0
    var i = 0
    while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
    return String.format(Locale.ROOT, "%.1f %s", v, units[i])
}

/** "3.4 MB/s"; a dash when nothing is moving. */
fun formatSpeed(bps: Long): String = if (bps <= 0) "—" else formatBytes(bps) + "/s"

/** "12.3 MB / 45.6 MB · 3.4 MB/s"; what is not known is left out, so this can be empty. */
fun transferText(p: EngineEvent.Progress?): String {
    val done = p?.bytesDone?.let(::formatBytes)
    val total = p?.bytesTotal?.let(::formatBytes)
    return listOfNotNull(
        if (done != null && total != null) "$done / $total" else done,
        p?.speedBps?.takeIf { it > 0 }?.let(::formatSpeed),
    ).joinToString(" · ")
}

/** "0:42", "12:05", "1:02:03". */
fun formatDuration(sec: Long): String {
    val h = sec / 3600
    val m = sec % 3600 / 60
    val s = sec % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
}

/** What was chosen, as short as in the format menu: "1080p60 HDR", "MP3 320". */
fun FormatChoice.shortLabel(): String = when (this) {
    is FormatChoice.Video -> "${height}p" + (if (fps >= 60) "$fps" else "") + (if (hdr) " HDR" else "")
    is FormatChoice.Audio -> when (preset) {
        AudioPreset.BEST_OPUS -> "Opus"
        AudioPreset.M4A_AAC -> "M4A"
        AudioPreset.MP3_320 -> "MP3 320"
        AudioPreset.MP3_128 -> "MP3 128"
    }
}
