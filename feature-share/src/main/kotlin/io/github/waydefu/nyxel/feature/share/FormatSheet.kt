package io.github.waydefu.nyxel.feature.share

import androidx.compose.foundation.background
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
                    Text(
                        stringResource(if (section.kind == MediaKind.VIDEO) R.string.share_section_video else R.string.share_section_audio),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    section.rows.forEach { FormatRow(it, onPick) }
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

@Composable
private fun FormatRow(row: FormatMenu.Row, onPick: (FormatMenu.Row) -> Unit) {
    val choice = row.choice
    val label = when (choice) {
        is FormatChoice.Video -> choice.label()
        is FormatChoice.Audio -> stringResource(choice.preset.labelRes())
    }
    val size = formatBytes(row.estimatedBytes)
    val description = stringResource(R.string.share_row_description, label, size) +
        if (row.highlighted) stringResource(R.string.share_row_last_used) else ""
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(role = Role.Button) { onPick(row) }
                .semantics(mergeDescendants = true) { contentDescription = description }
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (choice is FormatChoice.Video && choice.fps >= 60) Badge(stringResource(R.string.share_badge_60))
            if (choice is FormatChoice.Video && choice.hdr) Badge(stringResource(R.string.share_badge_hdr))
            Box(Modifier.weight(1f))
            if (row.highlighted) Text(stringResource(R.string.share_last_used_star), color = NyxelColors.Star)
            Text(size, color = NyxelColors.TextMuted)
        }
        if (choice == FormatChoice.Audio(AudioPreset.MP3_320)) {
            Text(
                stringResource(R.string.share_mp3_320_note),
                style = MaterialTheme.typography.bodySmall,
                color = NyxelColors.TextMuted,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}

@Composable
private fun Badge(text: String) = Text(
    text,
    style = MaterialTheme.typography.labelSmall,
    color = androidx.compose.ui.graphics.Color.White,
    modifier = Modifier.background(NyxelColors.MainGradient, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
)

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
