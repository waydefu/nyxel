package io.github.waydefu.nyxel.engine.ytdlp

import io.github.waydefu.nyxel.core.AudioOption
import io.github.waydefu.nyxel.core.AudioPreset
import io.github.waydefu.nyxel.core.Failure
import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.MediaInfo
import io.github.waydefu.nyxel.core.Outcome
import io.github.waydefu.nyxel.core.VideoOption
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.math.roundToLong

/** `yt-dlp -J` output to [MediaInfo]. Tolerates missing or null fields. */
internal object YtDlpInfoParser {
    private class Fmt(
        val ext: String?, val vcodec: String?, val acodec: String?, val height: Int?, val fps: Double?,
        val hdr: Boolean, val size: Long?,
    ) {
        val hasVideo get() = vcodec != null && vcodec != "none"
        val hasAudio get() = acodec != null && acodec != "none"
        val audioOnly get() = hasAudio && !hasVideo
    }

    fun parse(json: String): Outcome<MediaInfo> {
        val root = try {
            Json.parseToJsonElement(json) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: return err(FailureKind.ENGINE_BROKEN, "info json is not an object")
        if (root.str("_type") == "playlist") return err(FailureKind.UNSUPPORTED_SITE, "playlist")
        val id = root.str("id")
        val title = root.str("title")
        if (id == null || title == null) return err(FailureKind.ENGINE_OUTDATED, "info json lacks id or title")

        val duration = root.num("duration")?.roundToLong()
        val formats = (root["formats"] as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }.map(::fmt)
        return Outcome.Ok(
            MediaInfo(
                mediaId = id,
                title = title,
                uploader = root.str("uploader") ?: root.str("channel"),
                durationSec = duration,
                thumbnailUrl = root.str("thumbnail"),
                video = videoOptions(formats),
                audio = audioOptions(formats, duration),
            ),
        )
    }

    private fun err(kind: FailureKind, detail: String) = Outcome.Err(Failure(kind, detail, retryable = false))

    private fun JsonObject.prim(k: String): JsonPrimitive? = this[k].takeIf { it !is JsonNull } as? JsonPrimitive
    private fun JsonObject.str(k: String): String? = prim(k)?.takeIf { it.isString }?.content
    private fun JsonObject.num(k: String): Double? = prim(k)?.takeIf { !it.isString }?.doubleOrNull

    private fun fmt(o: JsonObject): Fmt {
        val dr = o.str("dynamic_range")
        return Fmt(
            ext = o.str("ext"), vcodec = o.str("vcodec"), acodec = o.str("acodec"),
            height = o.prim("height")?.takeIf { !it.isString }?.intOrNull ?: o.num("height")?.toInt(),
            fps = o.num("fps"),
            hdr = dr != null && dr != "SDR",
            size = o.prim("filesize")?.longOrNull ?: o.prim("filesize_approx")?.longOrNull
                ?: o.num("filesize")?.toLong() ?: o.num("filesize_approx")?.toLong(),
        )
    }

    private fun List<Fmt>.maxSize(): Long? = mapNotNull { it.size }.maxOrNull()

    private fun videoOptions(formats: List<Fmt>): List<VideoOption> {
        val audioOnly = formats.filter { it.audioOnly }
        val m4a = audioOnly.filter { it.ext == "m4a" }.maxSize()
        val opus = audioOnly.filter { it.acodec!!.startsWith("opus") }.maxSize()
        val anyAudio = audioOnly.maxSize()
        return formats.filter { it.hasVideo && it.height != null }
            .groupBy { Triple(it.height!!, if ((it.fps ?: 0.0) > 30) 60 else 30, it.hdr) }
            .map { (key, group) ->
                val (h, fps, hdr) = key
                val sized = group.filter { it.size != null }
                // Same codec preference as YtDlpArgs (<=1080: avc1) and yt-dlp's own sort above it (av01, then vp9).
                val preferred = if (h <= 1080) listOf("avc1") else listOf("av01", "vp9", "vp09")
                val chosen = preferred.firstNotNullOfOrNull { c -> sized.filter { it.vcodec!!.startsWith(c) }.ifEmpty { null } }
                    .orEmpty().ifEmpty { sized }.maxByOrNull { it.size!! }
                // The chosen format may already carry audio (progressive source): then it is used alone.
                val audio = if (h <= 1080) m4a ?: anyAudio else opus ?: anyAudio
                val bytes = chosen?.let { if (it.hasAudio) it.size else it.size!! + (audio ?: 0L) }
                VideoOption(h, fps, hdr, bytes)
            }
            .sortedWith(compareByDescending<VideoOption> { it.height }.thenByDescending { it.fps }.thenByDescending { it.hdr })
    }

    private fun audioOptions(formats: List<Fmt>, duration: Long?): List<AudioOption> {
        if (formats.none { it.hasAudio }) return emptyList()
        val audioOnly = formats.filter { it.audioOnly }
        return listOf(
            AudioOption(AudioPreset.BEST_OPUS, audioOnly.filter { it.acodec!!.startsWith("opus") }.maxSize()),
            AudioOption(AudioPreset.M4A_AAC, audioOnly.filter { it.acodec!!.startsWith("mp4a") }.maxSize()),
            AudioOption(AudioPreset.MP3_320, duration?.times(40000)),
            AudioOption(AudioPreset.MP3_128, duration?.times(16000)),
        )
    }
}
