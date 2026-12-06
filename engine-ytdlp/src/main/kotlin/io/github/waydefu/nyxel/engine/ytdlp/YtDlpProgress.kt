package io.github.waydefu.nyxel.engine.ytdlp

import io.github.waydefu.nyxel.core.EngineEvent
import io.github.waydefu.nyxel.core.Stage

/** One stdout line to a progress event, or null when the line is not progress. */
internal object YtDlpProgress {
    private val stages = listOf(
        "[Merger]" to Stage.MERGING,
        "[ExtractAudio]" to Stage.CONVERTING,
        "[VideoConvertor]" to Stage.CONVERTING,
        "[VideoRemuxer]" to Stage.CONVERTING,
        "[EmbedThumbnail]" to Stage.EMBEDDING,
        "[EmbedSubtitle]" to Stage.EMBEDDING,
        "[Metadata]" to Stage.EMBEDDING,
    )

    fun parse(line: String): EngineEvent.Progress? {
        val s = line.trim()
        if (s.startsWith(YtDlpArgs.PROGRESS_MARKER)) {
            val f = s.removePrefix(YtDlpArgs.PROGRESS_MARKER).trim().split('|')
            if (f.size < 5) return null
            val done = f[0].num()
            val total = f[1].num() ?: f[2].num()
            val fraction = if (done != null && total != null && total > 0) (done.toDouble() / total).toFloat().coerceIn(0f, 1f) else null
            return EngineEvent.Progress(Stage.DOWNLOADING, fraction, done, total, f[3].num(), f[4].num())
        }
        val stage = stages.firstOrNull { s.startsWith(it.first) }?.second ?: return null
        return EngineEvent.Progress(stage, null, null, null, null, null)
    }

    // yt-dlp prints NA for missing values and floats for speed/eta.
    private fun String.num(): Long? = trim().toDoubleOrNull()?.toLong()
}
