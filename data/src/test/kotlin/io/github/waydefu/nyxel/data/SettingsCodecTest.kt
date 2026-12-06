package io.github.waydefu.nyxel.data

import io.github.waydefu.nyxel.core.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SettingsCodecTest {
    @Test fun `default is empty and decodes back`() {
        assertEquals(emptyMap<String, String>(), SettingsCodec.encode(Settings()))
        assertEquals(Settings(), SettingsCodec.decode(emptyMap()))
    }

    @Test fun `full settings round-trip`() {
        val s = Settings(MediaKind.VIDEO, FormatChoice.Video(2160, 60, true), AudioPreset.BEST_OPUS)
        assertEquals(s, SettingsCodec.decode(SettingsCodec.encode(s)))
    }

    @Test fun `garbage falls back to null`() {
        val s = SettingsCodec.decode(mapOf("lastKind" to "X", "lastVideoHeight" to "a", "lastAudio" to "Y"))
        assertEquals(Settings(), s)
    }
}
