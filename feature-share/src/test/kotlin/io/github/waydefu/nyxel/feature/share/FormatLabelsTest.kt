package io.github.waydefu.nyxel.feature.share

import io.github.waydefu.nyxel.core.AudioPreset
import io.github.waydefu.nyxel.core.FormatChoice
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FormatLabelsTest {
    @Test fun `formats sizes`() {
        assertEquals("—", formatBytes(null))
        assertEquals("1.2 GB", formatBytes(1_288_490_188))
        assertEquals("268 MB", formatBytes(268L * 1024 * 1024))
        assertEquals("512 KB", formatBytes(512L * 1024))
    }

    @Test fun `labels rows and durations`() {
        assertEquals("1080p", FormatChoice.Video(1080, 60, true).label())
        assertEquals(4, AudioPreset.entries.map { it.labelRes() }.toSet().size)
        assertEquals("12:34", formatDuration(754))
        assertEquals("1:01:01", formatDuration(3661))
    }
}
