package io.github.waydefu.nyxel.engine.ytdlp

import io.github.waydefu.nyxel.core.EngineEvent
import io.github.waydefu.nyxel.core.Stage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** One stdout line to a progress event, or null when the line is not progress. Bytes are those of the current file only. */
internal object YtDlpProgress {
    /** One of the separate files yt-dlp downloads before merging them; [bytes] may be an estimate or unknown. */
    data class Part(val formatId: String, val bytes: Long?)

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
            val f = fields(s)
            if (f.size < 5) return null
            val done = f[0].num()
            val total = f[1].num() ?: f[2].num()
            val fraction = if (done != null && total != null && total > 0) (done.toDouble() / total).toFloat().coerceIn(0f, 1f) else null
            return EngineEvent.Progress(Stage.DOWNLOADING, fraction, done, total, f[3].num(), f[4].num())
        }
        val stage = stages.firstOrNull { s.startsWith(it.first) }?.second ?: return null
        return EngineEvent.Progress(stage, null, null, null, null, null)
    }

    /** Which part a progress line belongs to. */
    fun formatId(line: String): String? =
        line.trim().takeIf { it.startsWith(YtDlpArgs.PROGRESS_MARKER) }?.let(::fields)?.getOrNull(5)

    /** The plan line, or null when [line] is not one. Empty for a download that is a single file. */
    fun parsePlan(line: String): List<Part>? {
        val s = line.trim()
        if (!s.startsWith(YtDlpArgs.PLAN_MARKER)) return null
        val json = runCatching { Json.parseToJsonElement(s.removePrefix(YtDlpArgs.PLAN_MARKER).trim()) }.getOrNull()
        return (json as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = (o["format_id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            Part(id, o.bytes("filesize") ?: o.bytes("filesize_approx"))
        }
    }

    private fun fields(line: String) = line.removePrefix(YtDlpArgs.PROGRESS_MARKER).trim().split('|')

    private fun JsonObject.bytes(key: String): Long? = (this[key] as? JsonPrimitive)?.doubleOrNull?.toLong()?.takeIf { it > 0 }

    // yt-dlp prints NA for missing values and floats for speed/eta.
    private fun String.num(): Long? = trim().toDoubleOrNull()?.toLong()
}

/**
 * Turns yt-dlp's per-file progress into progress of the whole download: video and audio are separate files, so without
 * this the ring fills up, falls back to 0 % and fills again. The fraction never goes back within one attempt, also not when
 * yt-dlp corrects its size estimate of a fragmented stream. Fed by one reader thread.
 */
internal class YtDlpProgressTracker {
    private var parts: List<YtDlpProgress.Part> = emptyList()
    private var highest = 0f

    fun parse(line: String): EngineEvent.Progress? {
        YtDlpProgress.parsePlan(line)?.let { parts = it; return null }
        val p = YtDlpProgress.parse(line) ?: return null
        if (p.stage != Stage.DOWNLOADING) return p
        val overall = overall(p, YtDlpProgress.formatId(line))
        val fraction = overall.fraction ?: return overall
        highest = maxOf(highest, fraction)
        return overall.copy(fraction = highest)
    }

    private fun overall(p: EngineEvent.Progress, formatId: String?): EngineEvent.Progress {
        val index = parts.indexOfFirst { it.formatId == formatId }
        if (parts.size < 2 || index < 0) return p
        // The size seen while downloading beats the announced one, also for the parts after this file.
        p.bytesTotal?.let { seen -> parts = parts.mapIndexed { i, part -> if (i == index) part.copy(bytes = seen) else part } }
        val before = parts.take(index).map { it.bytes }
        val total = parts.map { it.bytes }.takeIf { null !in it }?.sumOf { it ?: 0L }
        val done = if (p.bytesDone == null || null in before) null else before.sumOf { it ?: 0L } + p.bytesDone!!
        if (total == null || done == null || total <= 0) {
            // A size is missing: count files instead, so progress still only moves forward.
            return p.copy(fraction = p.fraction?.let { (index + it) / parts.size }, bytesDone = done, bytesTotal = null, etaSec = null)
        }
        val speed = p.speedBps
        return p.copy(
            fraction = (done.toDouble() / total).toFloat().coerceIn(0f, 1f),
            bytesDone = done,
            bytesTotal = total,
            etaSec = if (speed != null && speed > 0) (total - done).coerceAtLeast(0) / speed else null,
        )
    }
}
