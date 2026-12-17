package io.github.waydefu.nyxel.feature.library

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
