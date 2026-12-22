package io.github.waydefu.nyxel.engine.ytdlp

import io.github.waydefu.nyxel.core.Failure
import io.github.waydefu.nyxel.core.FailureKind

/** One table of stderr patterns. The first matching row wins, so the order is part of the behaviour. */
internal object YtDlpErrorMapper {
    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private val rows: List<Pair<FailureKind, Regex>> = listOf(
        FailureKind.STORAGE_FULL to r("No space left on device|Disk quota exceeded"),
        FailureKind.STORAGE_DENIED to r("Errno 13|Permission denied"),
        FailureKind.DRM_PROTECTED to r("DRM protected"),
        FailureKind.UNSUPPORTED_SITE to r("Unsupported URL|is not a valid URL"),
        FailureKind.FORMAT_GONE to r("Requested format is not available"),
        FailureKind.GEO_BLOCKED to r("geo restriction|not available in your country|from your location"),
        FailureKind.RATE_LIMITED to r("not a bot|HTTP Error 429|Too Many Requests"),
        FailureKind.LOGIN_REQUIRED to r("--cookies|Private video|members only|confirm your age|registered users|login required"),
        FailureKind.POSTPROCESS_FAILED to r("Postprocessing:|ffmpeg"),
        // The media server said no although extraction worked: usually an old yt-dlp, sometimes the site itself.
        FailureKind.SITE_FAILED to r("HTTP Error 403"),
        // One fragment of a stream, not the whole video: a 404 here does not mean the video was removed.
        FailureKind.NETWORK to r("\\[download\\] Got error|fragment \\d+ not found"),
        FailureKind.UNAVAILABLE to r("video is unavailable|Video unavailable|has been removed|HTTP Error 404|HTTP Error 410"),
        FailureKind.ENGINE_OUTDATED to r("Unable to extract|Failed to extract any player response|nsig|Signature extraction failed|Please report this issue"),
        FailureKind.NETWORK to r("Unable to download webpage|urlopen error|timed out|Connection reset|name resolution|Network is unreachable|HTTP Error 5\\d\\d|IncompleteRead"),
    )
    private val retryable = setOf(
        FailureKind.NETWORK, FailureKind.RATE_LIMITED, FailureKind.FORMAT_GONE, FailureKind.SITE_FAILED, FailureKind.UNKNOWN,
    )
    private val url = Regex("""https?://([^\s/?#"'<>)]+)[^\s"'<>)]*""", RegexOption.IGNORE_CASE)

    @Suppress("UNUSED_PARAMETER")
    fun map(exitCode: Int, stderr: String): Failure {
        val kind = rows.firstOrNull { it.second.containsMatchIn(stderr) }?.first ?: FailureKind.UNKNOWN
        val lines = stderr.lines().filter { it.isNotBlank() }
        val line = lines.firstOrNull { "ERROR:" in it } ?: lines.lastOrNull()
        return Failure(kind, line?.let { url.replace(it, "$1").take(300) }, kind in retryable)
    }
}
