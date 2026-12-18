package io.github.waydefu.nyxel.engine.ytdlp

import io.github.waydefu.nyxel.core.AudioPreset
import io.github.waydefu.nyxel.core.AuthContext
import io.github.waydefu.nyxel.core.DownloadRequest
import io.github.waydefu.nyxel.core.FormatChoice
import io.github.waydefu.nyxel.core.SourceUrl
import java.io.File

/** Turns a user choice (meaning) into yt-dlp arguments. SPEC §4 lives here. */
internal object YtDlpArgs {
    /** Download lines start with this marker so [YtDlpProgress] never mistakes other output for progress. */
    const val PROGRESS_MARKER = "[nyxel]"

    private const val PROGRESS_TEMPLATE = "download:$PROGRESS_MARKER " +
        "%(progress.downloaded_bytes)s|%(progress.total_bytes)s|%(progress.total_bytes_estimate)s|" +
        "%(progress.speed)s|%(progress.eta)s"

    fun probeArgs(url: SourceUrl, auth: AuthContext, useJsRuntime: Boolean = true): List<String> =
        listOf("-J", "--no-playlist") +
            (if (useJsRuntime) emptyList() else listOf("--no-js-runtimes")) +
            cookies(auth) +
            url.value

    fun buildArgs(request: DownloadRequest, workDir: File, infoJson: File? = null): List<String> =
        // --print implies --quiet, which would hide the [Merger]/[ExtractAudio] stage lines: --no-quiet brings them back.
        listOf(
            "--no-playlist", "--newline", "--no-mtime",
            "-P", workDir.absolutePath,
            "-o", "%(id)s.%(ext)s",
            "--progress-template", PROGRESS_TEMPLATE,
            "--print", "after_move:filepath", "--no-quiet", "--progress",
        ) + formatArgs(request.choice) + cookies(request.auth) +
            if (infoJson != null) listOf("--load-info-json", infoJson.absolutePath) else listOf(request.url.value)

    private fun cookies(auth: AuthContext): List<String> = when (auth) {
        AuthContext.None -> emptyList()
        is AuthContext.CookieFile -> listOf("--cookies", auth.path)
    }

    private fun formatArgs(choice: FormatChoice): List<String> = when (choice) {
        is FormatChoice.Video -> videoArgs(choice)
        is FormatChoice.Audio -> when (choice.preset) {
            AudioPreset.BEST_OPUS -> listOf("-f", "ba[acodec^=opus]/ba/b", "-x", "--audio-format", "opus")
            AudioPreset.M4A_AAC -> listOf("-f", "ba[ext=m4a]/ba/b", "-x", "--audio-format", "m4a")
            AudioPreset.MP3_320 -> mp3("320K")
            AudioPreset.MP3_128 -> mp3("128K")
        }
    }

    private fun mp3(quality: String) = listOf("-f", "ba/b", "-x", "--audio-format", "mp3", "--audio-quality", quality)

    private fun videoArgs(v: FormatChoice.Video): List<String> {
        val fps = if (v.fps >= 60) "[fps>30]" else "[fps<=?30]"
        val hdr = if (v.hdr) "[dynamic_range!=SDR]" else "[dynamic_range=?SDR]"
        val sel = "[height=${v.height}]$fps$hdr"
        return if (v.height <= 1080) {
            listOf(
                "-f", "bv*$sel[vcodec^=avc1]+ba[ext=m4a]/bv*$sel+ba/b$sel",
                "--merge-output-format", "mp4",
            )
        } else {
            // shortcut: VP9/AV1 + Opus stay as the source made them; webm holds that, mkv is the fallback for AV1+AAC.
            listOf("-f", "bv*$sel+ba/b$sel", "--merge-output-format", "webm/mkv")
        }
    }
}
