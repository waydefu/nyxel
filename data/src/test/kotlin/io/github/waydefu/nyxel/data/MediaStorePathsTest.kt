package io.github.waydefu.nyxel.data

import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.MediaKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.IOException

class MediaStorePathsTest {
    @Test fun `relative path per kind`() {
        assertEquals("Movies/Nyxel", MediaStorePaths.relativePath(MediaKind.VIDEO))
        assertEquals("Music/Nyxel", MediaStorePaths.relativePath(MediaKind.AUDIO))
    }

    @Test fun `mime type from extension`() {
        val k = MediaKind.VIDEO
        assertEquals("video/mp4", MediaStorePaths.mimeType("mp4", k))
        assertEquals("video/webm", MediaStorePaths.mimeType(".WEBM", k))
        assertEquals("video/x-matroska", MediaStorePaths.mimeType("mkv", k))
        assertEquals("audio/mp4", MediaStorePaths.mimeType("m4a", MediaKind.AUDIO))
        assertEquals("audio/ogg", MediaStorePaths.mimeType("opus", MediaKind.AUDIO))
        assertEquals("audio/mpeg", MediaStorePaths.mimeType("mp3", MediaKind.AUDIO))
        assertEquals("audio/mpeg", MediaStorePaths.mimeType("xyz", MediaKind.AUDIO))
    }

    @Test fun `error kinds`() {
        assertEquals(FailureKind.STORAGE_FULL, MediaStorePaths.errorKind(IOException("write failed: ENOSPC (No space left on device)")))
        assertEquals(FailureKind.STORAGE_FULL, MediaStorePaths.errorKind(RuntimeException("x", IOException("No space left on device"))))
        assertEquals(FailureKind.STORAGE_DENIED, MediaStorePaths.errorKind(SecurityException("denied")))
        assertEquals(FailureKind.STORAGE_DENIED, MediaStorePaths.errorKind(IOException("boom")))
    }
}
