package io.github.waydefu.nyxel.feature.library

import io.github.waydefu.nyxel.core.*
import io.github.waydefu.nyxel.testing.InMemoryDownloadStore
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class LibraryThumbnailTest {
    private class Thumbs(val media: ByteArray?) : Thumbnails {
        val calls = mutableListOf<String>()
        override suspend fun fromUrl(url: String): ByteArray { calls += "url $url"; return byteArrayOf(1) }
        override suspend fun fromMedia(contentUri: String): ByteArray? { calls += "media $contentUri"; return media }
    }

    private fun rec(state: DownloadState, thumb: String? = "https://i.ytimg.com/vi/x/hq.jpg") = DownloadRecord(
        DownloadId("a"), SourceUrl.parse("https://youtu.be/x")!!, FormatChoice.Audio(AudioPreset.MP3_128),
        MediaSnapshot("x", "T", null, thumb, null, null), state, 0,
    )

    private fun vm(t: Thumbs) = LibraryViewModel(object : LibraryDependencies {
        override val store = InMemoryDownloadStore()
        override val controller: DownloadController get() = error("unused")
        override val library: MediaLibrary get() = error("unused")
        override val thumbnails = t
    })

    private val done = DownloadState.Completed(SavedMedia("content://m/1", "a.mp3", 1))

    @Test fun `saved file uses the system thumbnail`() = runTest {
        val t = Thumbs(byteArrayOf(9))
        assertArrayEquals(byteArrayOf(9), vm(t).thumbnail(rec(done)))
        assertEquals(listOf("media content://m/1"), t.calls)
    }

    @Test fun `saved file without one falls back to the site's`() = runTest {
        val t = Thumbs(null)
        assertArrayEquals(byteArrayOf(1), vm(t).thumbnail(rec(done)))
        assertEquals(listOf("media content://m/1", "url https://i.ytimg.com/vi/x/hq.jpg"), t.calls)
    }

    @Test fun `not saved yet uses the site's, and none means placeholder`() = runTest {
        val t = Thumbs(byteArrayOf(9))
        assertArrayEquals(byteArrayOf(1), vm(t).thumbnail(rec(DownloadState.Failed(Failure(FailureKind.NETWORK, null, true)))))
        assertNull(vm(t).thumbnail(rec(DownloadState.Queued, thumb = null)))
        assertEquals(listOf("url https://i.ytimg.com/vi/x/hq.jpg"), t.calls)
    }
}
