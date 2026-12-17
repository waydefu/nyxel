package io.github.waydefu.nyxel.feature.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import io.github.waydefu.nyxel.core.DownloadId
import io.github.waydefu.nyxel.core.DownloadRecord
import io.github.waydefu.nyxel.core.DownloadState
import io.github.waydefu.nyxel.ui.NyxelColors
import io.github.waydefu.nyxel.ui.NyxelTheme
import io.github.waydefu.nyxel.ui.Thumbnail
import io.github.waydefu.nyxel.ui.messageRes

private val MinTouch = 44.dp

@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit,
    onOpen: (contentUri: String, mimeHint: String?) -> Unit,
    modifier: Modifier = Modifier,
    thumbnail: suspend (DownloadRecord) -> ByteArray? = { null },
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var pendingDelete by remember { mutableStateOf<DownloadRecord?>(null) }

    Column(modifier.fillMaxSize().background(NyxelColors.Background).padding(16.dp)) {
        SpeedPanel(state)
        Spacer(Modifier.size(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tab(stringResource(R.string.tab_downloading), tab == 0) { tab = 0 }
            Tab(stringResource(R.string.tab_completed), tab == 1) { tab = 1 }
        }
        Spacer(Modifier.size(12.dp))
        val list = if (tab == 0) state.downloading else state.completed
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                Text(
                    stringResource(if (tab == 0) R.string.empty_downloading else R.string.empty_completed),
                    color = NyxelColors.TextMuted,
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.id.value }) { rec ->
                    ItemRow(rec, onEvent, onOpen, thumbnail, onLongPress = { pendingDelete = rec })
                }
            }
        }
    }

    pendingDelete?.let { rec ->
        DeleteDialog(
            showFileOption = rec.state is DownloadState.Completed,
            onConfirm = { alsoFile -> onEvent(LibraryEvent.Delete(rec.id, alsoFile)); pendingDelete = null },
            onDismiss = { pendingDelete = null },
        )
    }
    if (state.deleteError != null) {
        AlertDialog(
            onDismissRequest = { onEvent(LibraryEvent.DismissError) },
            confirmButton = {
                TextButton({ onEvent(LibraryEvent.DismissError) }, Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.dismiss))
                }
            },
            title = { Text(stringResource(R.string.delete_error)) },
            text = { Text(stringResource(state.deleteError.messageRes())) },
        )
    }
}

@Composable
private fun SpeedPanel(state: LibraryUiState) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(NyxelColors.PanelRaised)
            .border(1.dp, NyxelColors.PanelBorder, RoundedCornerShape(20.dp)).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.total_speed), color = NyxelColors.TextMuted, fontSize = 12.sp)
            Text(formatSpeed(state.totalSpeedBps), color = NyxelColors.Text, fontSize = 32.sp, fontWeight = FontWeight.Bold)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(stringResource(R.string.count_running, state.runningCount), color = NyxelColors.Text, fontSize = 14.sp)
            Text(stringResource(R.string.count_waiting, state.waitingCount), color = NyxelColors.TextMuted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun Tab(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = CircleShape
    Box(
        Modifier.defaultMinSize(minHeight = MinTouch).clip(shape)
            .then(if (selected) Modifier.background(NyxelColors.MainGradient) else Modifier.border(1.dp, NyxelColors.PanelBorder, shape))
            .combinedClickableOnly(onClick).padding(horizontal = 20.dp),
        Alignment.Center,
    ) {
        Text(label, color = if (selected) androidx.compose.ui.graphics.Color.White else NyxelColors.TextMuted)
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableOnly(onClick: () -> Unit) = combinedClickable(onClick = onClick)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemRow(
    rec: DownloadRecord,
    onEvent: (LibraryEvent) -> Unit,
    onOpen: (String, String?) -> Unit,
    thumbnail: suspend (DownloadRecord) -> ByteArray?,
    onLongPress: () -> Unit,
) {
    val st = rec.state
    val done = st as? DownloadState.Completed
    val title = rec.media.title
    val openCd = stringResource(R.string.open_cd, title)
    val click = if (done != null) { { onOpen(done.media.contentUri, rec.mimeHint()) } } else { {} }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(NyxelColors.Panel)
            .border(1.dp, NyxelColors.PanelBorder, RoundedCornerShape(16.dp))
            .combinedClickable(onClick = click, onLongClick = onLongPress)
            .then(if (done != null) Modifier.semantics { contentDescription = openCd } else Modifier)
            .heightIn(min = 72.dp).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (done == null && st !is DownloadState.Failed) {
            Ring(ringFraction(st), paused = st == DownloadState.Paused, title)
        } else {
            // Key on "saved or not": a completed item switches from the site's thumbnail to the saved file's.
            Thumbnail(rec.id.value to (done != null), { thumbnail(rec) }, Modifier.size(width = 80.dp, height = 45.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = NyxelColors.Text, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            rec.media.uploader?.let { Text(it, color = NyxelColors.TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            when (st) {
                is DownloadState.Completed -> Text(formatBytes(st.media.bytes), color = NyxelColors.TextMuted, fontSize = 12.sp)
                is DownloadState.Failed -> Text(stringResource(st.failure.kind.messageRes()), color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                else -> {
                    val p = (st as? DownloadState.Running)?.progress
                    val unknown = stringResource(R.string.unknown_size)
                    val bytes = "${p?.bytesDone?.let(::formatBytes) ?: unknown} / ${p?.bytesTotal?.let(::formatBytes) ?: unknown}"
                    Text(stringResource(stageStringRes(st)) + "  " + bytes, color = NyxelColors.TextMuted, fontSize = 12.sp)
                }
            }
        }
        when (st) {
            is DownloadState.Completed -> Unit
            is DownloadState.Failed -> {
                ItemButton(stringResource(R.string.retry), stringResource(R.string.retry_cd, title)) { onEvent(LibraryEvent.Retry(rec.id)) }
                ItemButton(stringResource(R.string.remove), stringResource(R.string.remove_cd, title)) { onEvent(LibraryEvent.Delete(rec.id, alsoFile = false)) }
            }
            else -> ItemButton(stringResource(R.string.cancel), stringResource(R.string.cancel_cd, title)) { onEvent(LibraryEvent.Cancel(rec.id)) }
        }
    }
}

@Composable
private fun ItemButton(label: String, description: String, onClick: () -> Unit) {
    TextButton(
        onClick,
        Modifier.defaultMinSize(minWidth = MinTouch, minHeight = 48.dp).semantics { contentDescription = description },
    ) { Text(label, color = NyxelColors.Star) }
}

@Composable
private fun Ring(fraction: Float, paused: Boolean, title: String) {
    val pct = (fraction * 100).toInt()
    val cd = stringResource(R.string.progress_cd, title, pct)
    Box(Modifier.size(48.dp).semantics { contentDescription = cd }, Alignment.Center) {
        Canvas(Modifier.size(48.dp)) {
            val stroke = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
            val inset = stroke.width / 2
            val arcSize = Size(size.width - stroke.width, size.height - stroke.width)
            drawArc(NyxelColors.PanelBorder, 0f, 360f, false, Offset(inset, inset), arcSize, style = stroke)
            if (fraction > 0f) {
                val sweep = Brush.sweepGradient(listOf(RingStart, RingMid, RingEnd, RingStart), center)
                // Sweep gradients start at 3 o'clock; rotate so the arc starts at 12.
                rotate(-90f) {
                    if (paused) drawArc(NyxelColors.Paused, 0f, 360f * fraction, false, Offset(inset, inset), arcSize, style = stroke)
                    else drawArc(sweep, 0f, 360f * fraction, false, Offset(inset, inset), arcSize, style = stroke)
                }
            }
        }
        Text("$pct", color = if (paused) NyxelColors.TextMuted else NyxelColors.Text, fontSize = 11.sp)
    }
}

private val RingStart = androidx.compose.ui.graphics.Color(0xFF6A4BFF)
private val RingMid = androidx.compose.ui.graphics.Color(0xFFA86BFF)
private val RingEnd = androidx.compose.ui.graphics.Color(0xFFE58BFF)

@Composable
private fun DeleteDialog(showFileOption: Boolean, onConfirm: (Boolean) -> Unit, onDismiss: () -> Unit) {
    var alsoFile by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_title)) },
        text = {
            if (showFileOption) {
                val label = stringResource(R.string.delete_also_file)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).combinedClickableOnly { alsoFile = !alsoFile },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(alsoFile, onCheckedChange = null, Modifier.semantics { contentDescription = label })
                    Spacer(Modifier.width(8.dp))
                    Text(label)
                }
            }
        },
        confirmButton = {
            TextButton({ onConfirm(showFileOption && alsoFile) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.delete_confirm)) }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.dialog_cancel)) }
        },
    )
}
