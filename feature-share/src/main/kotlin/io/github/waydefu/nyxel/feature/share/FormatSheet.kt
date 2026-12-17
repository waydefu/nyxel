package io.github.waydefu.nyxel.feature.share

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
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
import io.github.waydefu.nyxel.ui.NyxelColors
import io.github.waydefu.nyxel.ui.NyxelTheme
import io.github.waydefu.nyxel.ui.messageRes

/** Stateless sheet content (docs/ARCHITECTURE.md §6). */
@Composable
fun FormatSheet(
    state: ShareUiState,
    onPick: (FormatMenu.Row) -> Unit,
    onDownloadAgain: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (state) {
            ShareUiState.Loading -> {
                Header(null)
                Text(stringResource(R.string.share_loading_description), color = NyxelColors.TextMuted)
            }
            ShareUiState.Invalid -> Message(stringResource(R.string.share_invalid))
            is ShareUiState.Error -> Message(stringResource(state.kind.messageRes()))
            is ShareUiState.Menu -> {
                Header(state.info)
                state.menu.sections.forEach { section ->
                    val video = section.kind == MediaKind.VIDEO
                    SectionTitle(
                        stringResource(if (video) R.string.share_section_video else R.string.share_section_audio),
                        stringResource(if (video) R.string.share_section_video_en else R.string.share_section_audio_en),
                    )
                    // Chunked rows, not a lazy grid: the sheet already scrolls.
                    section.rows.chunked(if (video) 3 else 4).forEach { chunk ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            chunk.forEach { Tile(it, Modifier.weight(1f), onPick) }
                            repeat((if (video) 3 else 4) - chunk.size) { Box(Modifier.weight(1f)) }
                        }
                    }
                    if (section.rows.any { it.choice == FormatChoice.Audio(AudioPreset.MP3_320) }) {
                        Text(
                            stringResource(R.string.share_mp3_320_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = NyxelColors.TextMuted,
                        )
                    }
                }
            }
            is ShareUiState.AlreadyDownloaded -> {
                Text(stringResource(R.string.share_already_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.share_already_body))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onDownloadAgain, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.share_already_again))
                    }
                    OutlinedButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.share_already_cancel))
                    }
                }
            }
            ShareUiState.Done -> Unit
        }
    }
}

@Composable
private fun Message(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(vertical = 16.dp))

@Composable
private fun Header(info: MediaInfo?) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        // Thumbnail loading is pending: no image library yet, so a placeholder box stays (info.thumbnailUrl unused).
        Box(
            Modifier.size(width = 112.dp, height = 63.dp).background(NyxelColors.PanelRaised, RoundedCornerShape(8.dp))
                .semantics { contentDescription = "" },
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (info == null) {
                repeat(2) { Box(Modifier.fillMaxWidth(if (it == 0) 0.9f else 0.5f).heightIn(min = 14.dp).background(NyxelColors.PanelRaised, RoundedCornerShape(4.dp))) }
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
private val MainGradient = Brush.linearGradient(listOf(Color(0xFF4A2BD8), Color(0xFF7E3FEF), Color(0xFFA445D2)))

@Composable
private fun SectionTitle(zh: String, en: String) = Text(
    buildAnnotatedString {
        append(zh)
        append(' ')
        withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = NyxelColors.TextMuted)) { append(en) }
    },
    style = MaterialTheme.typography.titleMedium,
    modifier = Modifier.padding(top = 8.dp),
)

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
        else -> Modifier.border(1.dp, NyxelColors.PanelBorder, TileShape)
    }
    Box(
        modifier.heightIn(min = 72.dp).height(72.dp)
            .clip(TileShape)
            .background(if (pressed) MainGradient else SolidColor(NyxelColors.Panel), TileShape)
            .then(border)
            .clickable(interactionSource = source, indication = null, role = Role.Button) { onPick(row) }
            .semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            // Two lines only: three did not fit in the 72dp tile on a real phone (size line clipped).
            Text(main, color = textColor, fontSize = mainSize.sp, lineHeight = mainSize.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(if (detail.isEmpty()) size else "$detail · $size", color = mutedColor, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
        }
        if (row.highlighted) Star(Modifier.align(Alignment.TopEnd).padding(6.dp).size(12.dp))
    }
}

/** Gold four-point star. */
@Composable
private fun Star(modifier: Modifier) = Canvas(modifier) {
    val c = center
    val r = size.minDimension / 2
    val k = r * 0.25f
    val path = Path().apply {
        moveTo(c.x, c.y - r)
        lineTo(c.x + k, c.y - k); lineTo(c.x + r, c.y); lineTo(c.x + k, c.y + k)
        lineTo(c.x, c.y + r); lineTo(c.x - k, c.y + k); lineTo(c.x - r, c.y); lineTo(c.x - k, c.y - k)
        close()
    }
    drawPath(path, NyxelColors.Star)
}

private val previewInfo = MediaInfo(
    "id", "示範影片標題", "示範頻道", 754, null,
    listOf(VideoOption(1080, 60, true, 1_288_490_188), VideoOption(720, 30, false, 281_018_368)),
    listOf(
        io.github.waydefu.nyxel.core.AudioOption(AudioPreset.BEST_OPUS, 9_000_000),
        io.github.waydefu.nyxel.core.AudioOption(AudioPreset.MP3_320, null),
    ),
)

@Preview @Composable private fun LoadingPreview() = NyxelTheme { FormatSheet(ShareUiState.Loading, {}, {}, {}) }

@Preview @Composable private fun MenuPreview() = NyxelTheme {
    FormatSheet(
        ShareUiState.Menu(previewInfo, FormatMenu.build(previewInfo, io.github.waydefu.nyxel.core.Settings())),
        {}, {}, {},
    )
}

@Preview @Composable private fun ErrorPreview() = NyxelTheme { FormatSheet(ShareUiState.Error(FailureKind.NETWORK), {}, {}, {}) }
