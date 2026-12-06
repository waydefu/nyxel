package io.github.waydefu.nyxel.download

import io.github.waydefu.nyxel.core.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class NotificationTextTest {
    @Test fun percentAndBytes() {
        val t = progressText(prog(f = 0.426f, done = 1_048_576, total = 10_485_760))
        assertEquals(ProgressText(42, "1.0 MB / 10.0 MB", Stage.DOWNLOADING), t)
    }

    @Test fun unknownProgressIsIndeterminate() {
        assertEquals(ProgressText(null, null, Stage.DOWNLOADING), progressText(null))
        assertEquals(ProgressText(null, null, Stage.MERGING), progressText(prog(Stage.MERGING, f = null)))
    }

    @Test fun mime() {
        assertEquals("audio/*", mimeFor(MediaKind.AUDIO))
        assertEquals("video/*", mimeFor(MediaKind.VIDEO))
    }

    @Test fun resultIdDiffersFromProgressId() {
        val id = DownloadId("x")
        assertNotEquals(notificationId(id), resultNotificationId(id))
    }
}
