package io.github.waydefu.nyxel.feature.share

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.waydefu.nyxel.core.AudioPreset
import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.FormatChoice
import io.github.waydefu.nyxel.core.MediaInfo
import io.github.waydefu.nyxel.core.MediaKind
import io.github.waydefu.nyxel.core.VideoOption
import io.github.waydefu.nyxel.ui.BilingualText
import io.github.waydefu.nyxel.ui.FourPointStar
import io.github.waydefu.nyxel.ui.NyxelColors
import io.github.waydefu.nyxel.ui.NyxelTheme
import io.github.waydefu.nyxel.ui.Placeholder
import io.github.waydefu.nyxel.ui.PrimaryButton
import io.github.waydefu.nyxel.ui.SecondaryButton
import io.github.waydefu.nyxel.ui.Thumbnail
import io.github.waydefu.nyxel.ui.messageRes

/** Stateless sheet content (docs/ARCHITECTURE.md §6). */
@Composable
fun FormatSheet(
    state: ShareUiState,
    onPick: (FormatMenu.Row) -> Unit,
    onDownloadAgain: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    thumbnail: suspend (url: String) -> ByteArray? = { null },
) {
    Column(modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (state) {
            ShareUiState.Loading -> Waiting(stringResource(R.string.share_loading_description), thumbnail)
            ShareUiState.UpdatingEngine -> Waiting(stringResource(R.string.share_updating_engine), thumbnail)
            ShareUiState.Invalid -> {
                Message(stringResource(R.string.share_invalid), stringResource(R.string.share_invalid_hint))
                SecondaryButton(stringResource(R.string.share_close), onCancel)
            }
            is ShareUiState.Error -> {
                Message(stringResource(R.string.share_error_title), stringResource(state.kind.messageRes()))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.canRetry) PrimaryButton(stringResource(R.string.share_retry), onRetry)
                    SecondaryButton(stringResource(R.string.share_close), onCancel)
                }
            }
            is ShareUiState.Menu -> {
                Header(state.info, thumbnail)
                state.menu.sections.forEach { section ->
                    val video = section.kind == MediaKind.VIDEO
                    BilingualText(
                        stringResource(if (video) R.string.share_section_video else R.string.share_section_audio),
                        stringResource(if (video) R.string.share_section_video_en else R.string.share_section_audio_en),
                        Modifier.padding(top = 8.dp).semantics { heading() },
                    )
                    // Chunked rows, not a lazy grid: the sheet already scrolls.
                    Tiles(section.rows, columns = if (video) 3 else 4, onPick)
                    if (section.rows.any { it.choice == FormatChoice.Audio(AudioPreset.MP3_320) }) {
                        Text(
                            stringResource(R.string.share_mp3_320_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = NyxelColors.TextMuted,
                        )
                    }
                }
                if (state.rest != Rest.NOT_EXPECTED) LateFormats(state.menu.late, reading = state.rest == Rest.READING, onPick)
            }
            is ShareUiState.AlreadyDownloaded -> {
                Header(state.info, thumbnail)
                Message(stringResource(R.string.share_already_title), stringResource(R.string.share_already_body))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(stringResource(R.string.share_already_again), onDownloadAgain)
                    SecondaryButton(stringResource(R.string.share_already_cancel), onCancel)
                }
            }
            ShareUiState.Enqueued, ShareUiState.Done -> Unit
        }
    }
}

@Composable
private fun Tiles(rows: List<FormatMenu.Row>, columns: Int, onPick: (FormatMenu.Row) -> Unit) = rows.chunked(columns).forEach { chunk ->
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        chunk.forEach { Tile(it, Modifier.weight(1f), onPick) }
        repeat(columns - chunk.size) { Box(Modifier.weight(1f)) }
    }
}

/** Always one row of tiles high: the sheet stands on the bottom edge, so growing would move every tile above. */
@Composable
private fun LateFormats(rows: List<FormatMenu.Row>, reading: Boolean, onPick: (FormatMenu.Row) -> Unit) {
    BilingualText(
        stringResource(R.string.share_section_late),
        stringResource(R.string.share_section_late_en),
        Modifier.padding(top = 8.dp).semantics { heading() },
    )
    if (rows.size > 3) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { Tile(it, Modifier.width(112.dp), onPick) }
        }
    } else if (rows.isNotEmpty()) {
        Tiles(rows, columns = 3, onPick)
    } else {
        Box(Modifier.fillMaxWidth().heightIn(min = 72.dp), contentAlignment = Alignment.CenterStart) {
            Text(
                stringResource(if (reading) R.string.share_late_reading else R.string.share_late_none),
                color = NyxelColors.TextMuted,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun Message(title: String, body: String) = Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = NyxelColors.Text)
    Text(body, color = NyxelColors.TextMuted)
}

/** The shape of the menu that is coming, so the sheet does not jump when it arrives. */
@Composable
private fun Waiting(text: String, thumbnail: suspend (String) -> ByteArray?) {
    Header(null, thumbnail)
    Text(text, color = NyxelColors.TextMuted, modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
    listOf(3, 4).forEach { columns ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(columns) { Placeholder(Modifier.weight(1f).height(72.dp), corner = 12.dp) }
        }
    }
}

@Composable
private fun Header(info: MediaInfo?, thumbnail: suspend (String) -> ByteArray?) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val url = info?.thumbnailUrl
        Thumbnail(url, { url?.let { thumbnail(it) } }, Modifier.size(width = 112.dp, height = 63.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (info == null) {
                repeat(2) { Placeholder(Modifier.fillMaxWidth(if (it == 0) 0.9f else 0.5f).height(14.dp)) }
            } else {
                Text(info.title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                Text(
                    listOfNotNull(info.uploader, info.durationSec?.let(::formatDuration)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = NyxelColors.TextMuted,
                )
            }
        }
    }
}

internal fun formatDuration(sec: Long): String {
    val h = sec / 3600
    val m = sec % 3600 / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private val TileShape = RoundedCornerShape(12.dp)

@Composable
private fun Tile(row: FormatMenu.Row, modifier: Modifier, onPick: (FormatMenu.Row) -> Unit) {
    val choice = row.choice
    val main: String
    val detail: String
    val name: String
    val mainSize: Int
    when (choice) {
        is FormatChoice.Video -> {
            main = choice.mainLabel()
            val fps = if (choice.fps >= 60) stringResource(R.string.share_badge_60) else ""
            detail = "p$fps" + if (choice.hdr) " " + stringResource(R.string.share_badge_hdr) else ""
            name = choice.spokenLabel()
            mainSize = 22
        }
        is FormatChoice.Audio -> {
            main = stringResource(choice.preset.mainRes())
            detail = "" // 4 columns are too narrow for "AAC · 302 KB" (seen on device): the title carries the format.
            name = stringResource(choice.preset.labelRes())
            mainSize = 16
        }
    }
    val size = formatBytes(row.estimatedBytes)
    val description = tileDescription(
        name,
        stringResource(R.string.share_size_about, size),
        if (row.highlighted) stringResource(R.string.share_last_used) else null,
    )
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val textColor = if (pressed) Color.White else NyxelColors.Text
    val mutedColor = if (pressed) Color.White else NyxelColors.TextMuted
    val border = when {
        row.highlighted -> Modifier.border(1.5.dp, NyxelColors.RingGradient, TileShape)
        else -> Modifier.border(1.dp, NyxelColors.ControlBorder, TileShape)
    }
    Box(
        modifier.heightIn(min = 72.dp).height(72.dp)
            .clip(TileShape)
            .background(if (pressed) NyxelColors.MainGradient else SolidColor(NyxelColors.Panel), TileShape)
            .then(border)
            .clickable(interactionSource = source, indication = null, role = Role.Button) { onPick(row) }
            .semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            // Two lines only: three did not fit in the 72dp tile on a real phone (size line clipped).
            Text(main, color = textColor, fontSize = mainSize.sp, lineHeight = mainSize.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(if (detail.isEmpty()) size else "$detail · $size", color = mutedColor, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
        }
        if (row.highlighted) FourPointStar(Modifier.align(Alignment.TopEnd).padding(6.dp).size(12.dp))
    }
}

private val previewInfo = MediaInfo(
    "id", "示範影片標題", "示範頻道", 754, null,
    listOf(VideoOption(1080, 60, true, 1_288_490_188), VideoOption(720, 30, false, 281_018_368)),
    listOf(
        io.github.waydefu.nyxel.core.AudioOption(AudioPreset.BEST_OPUS, 9_000_000),
        io.github.waydefu.nyxel.core.AudioOption(AudioPreset.MP3_320, null),
    ),
)

@Preview @Composable private fun LoadingPreview() = NyxelTheme { FormatSheet(ShareUiState.Loading, {}, {}, {}, {}) }

@Preview @Composable private fun MenuPreview() = NyxelTheme {
    FormatSheet(
        ShareUiState.Menu(previewInfo, FormatMenu.build(previewInfo, io.github.waydefu.nyxel.core.Settings())),
        {}, {}, {}, {},
    )
}

@Preview @Composable private fun ReadingRestPreview() = NyxelTheme {
    FormatSheet(
        ShareUiState.Menu(previewInfo, FormatMenu.build(previewInfo, io.github.waydefu.nyxel.core.Settings()), Rest.READING),
        {}, {}, {}, {},
    )
}

@Preview @Composable private fun ErrorPreview() = NyxelTheme { FormatSheet(ShareUiState.Error(FailureKind.NETWORK, canRetry = true), {}, {}, {}, {}) }
