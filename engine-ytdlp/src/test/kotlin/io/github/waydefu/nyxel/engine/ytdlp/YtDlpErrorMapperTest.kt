package io.github.waydefu.nyxel.engine.ytdlp

import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.FailureKind.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class YtDlpErrorMapperTest {
    private fun kind(s: String) = YtDlpErrorMapper.map(1, s).kind
    private fun real(n: String) = YtDlpErrorMapperTest::class.java.getResource("/fixtures/$n")!!.readText()

    @Test fun oneSamplePerRow() {
        val samples = listOf(
            STORAGE_FULL to "ERROR: unable to write: [Errno 28] No space left on device",
            STORAGE_DENIED to "ERROR: [Errno 13] Permission denied: '/x'",
            DRM_PROTECTED to "ERROR: [youtube] x: This video is DRM protected",
            UNSUPPORTED_SITE to "ERROR: Unsupported URL: https://example.com/a",
            FORMAT_GONE to "ERROR: [youtube] x: Requested format is not available. Use --list-formats",
            GEO_BLOCKED to "ERROR: [youtube] x: The uploader video is not available in your country",
            RATE_LIMITED to "ERROR: HTTP Error 429: Too Many Requests",
            LOGIN_REQUIRED to "ERROR: [youtube] x: Private video. Sign in",
            POSTPROCESS_FAILED to "ERROR: Postprocessing: Conversion failed!",
            UNAVAILABLE to "ERROR: [youtube] x: Video unavailable",
            ENGINE_OUTDATED to "ERROR: [youtube] x: Unable to extract initial data; please report this issue",
            NETWORK to "ERROR: Unable to download video data: <urlopen error timed out>",
            SITE_FAILED to "ERROR: unable to download video data: HTTP Error 403: Forbidden",
            UNKNOWN to "ERROR: something nobody has seen",
        )
        samples.forEach { (k, s) -> assertEquals(k, kind(s), s) }
        assertEquals(FailureKind.entries.toSet() - setOf(ENGINE_BROKEN), samples.map { it.first }.toSet())
    }

    @Test fun realSamples() {
        assertEquals(UNAVAILABLE, kind(real("err1.txt")))
        assertEquals(UNAVAILABLE, kind(real("err2.txt")))
        assertEquals(LOGIN_REQUIRED, kind(real("err4.txt")))
    }

    @Test fun orderingCases() {
        assertEquals(RATE_LIMITED, kind("ERROR: Sign in to confirm you're not a bot. Use --cookies-from-browser or --cookies"))
        assertEquals(UNAVAILABLE, kind("ERROR: [generic] x: Unable to download webpage: HTTP Error 404: Not Found"))
        assertEquals(STORAGE_FULL, kind("ERROR: ffmpeg: No space left on device"))
        assertEquals(POSTPROCESS_FAILED, kind("ERROR: ffmpeg exited with code 1"))
        assertEquals(NETWORK, kind("ERROR: Unable to download webpage: HTTP Error 503"))
        // stderr of yt-dlp 2026.12.12 when one fragment of a stream is missing: the video itself still exists.
        assertEquals(NETWORK, kind("ERROR: [download] Got error: HTTP Error 404: File not found\nERROR: fragment 6 not found, unable to continue"))
    }

    @Test fun caseInsensitive() = assertEquals(UNAVAILABLE, kind("error: VIDEO UNAVAILABLE"))

    @Test fun retryable() {
        for (k in listOf("timed out" to true, "HTTP Error 403" to true, "HTTP Error 429" to true, "Requested format is not available" to true, "xyz" to true,
            "Private video" to false, "Video unavailable" to false, "DRM protected" to false)) {
            assertEquals(k.second, YtDlpErrorMapper.map(1, k.first).retryable, k.first)
        }
    }

    @Test fun detailIsFirstErrorLineWithHostOnly() {
        val f = YtDlpErrorMapper.map(1, "WARNING: noise https://a.example/x\nERROR: [x] fetch https://cdn.example.com/v/1?sig=SECRET failed (http://b.example:8080/p)\nlast")
        assertEquals("ERROR: [x] fetch cdn.example.com failed (b.example:8080)", f.detail)
        assertFalse(f.detail!!.contains("SECRET"))
    }

    @Test fun detailFallsBackToLastLineAndIsCapped() {
        assertEquals("tail", YtDlpErrorMapper.map(1, "first\ntail\n\n").detail)
        assertEquals(300, YtDlpErrorMapper.map(1, "ERROR: " + "a".repeat(500)).detail!!.length)
        assertTrue(YtDlpErrorMapper.map(1, "").detail == null)
    }
}
