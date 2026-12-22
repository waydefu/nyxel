package io.github.waydefu.nyxel.feature.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.waydefu.nyxel.core.DownloadRecord
import io.github.waydefu.nyxel.core.DownloadState
import io.github.waydefu.nyxel.core.isCancellable
import io.github.waydefu.nyxel.ui.BilingualText
import io.github.waydefu.nyxel.ui.Gauge3d
import io.github.waydefu.nyxel.ui.MinTouch
import io.github.waydefu.nyxel.ui.NyxelColors
import io.github.waydefu.nyxel.ui.PrimaryButton
import io.github.waydefu.nyxel.ui.ProgressRing
import io.github.waydefu.nyxel.ui.R as UiR
import io.github.waydefu.nyxel.ui.SecondaryButton
import io.github.waydefu.nyxel.ui.Thumbnail
import io.github.waydefu.nyxel.ui.messageRes

/** Below this height (a phone on its side) the panel moves next to the list, which would otherwise get two rows. */
private val ShortScreen = 480.dp

/**
 * Stateless (docs/ARCHITECTURE.md §6). Transparent: the caller draws the backdrop. [onPaste] opens the format menu for the
 * link in the clipboard and returns false when there is none; it is called only when the button is tapped.
 */
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit,
    onOpen: (contentUri: String, mimeHint: String?) -> Unit,
    onShare: (contentUri: String, mimeHint: String?) -> Unit,
    onPaste: () -> Boolean,
    modifier: Modifier = Modifier,
    thumbnail: suspend (DownloadRecord) -> ByteArray? = { null },
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var pendingDelete by remember { mutableStateOf<DownloadRecord?>(null) }
    var nothingToPaste by rememberSaveable { mutableStateOf(false) }
    val list: @Composable (Modifier) -> Unit = {
        ItemList(
            tab, if (tab == 0) state.downloading else state.completed, onEvent, onOpen, onShare, { nothingToPaste = !onPaste() },
            thumbnail, { r -> pendingDelete = r }, it,
        )
    }

    BoxWithConstraints(modifier.fillMaxSize(), Alignment.TopCenter) {
        if (maxHeight < ShortScreen && maxWidth > maxHeight) {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(
                    Modifier.width(280.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SpeedPanel(state)
                    Tabs(tab, state) { tab = it }
                }
                list(Modifier.weight(1f))
            }
        } else {
            Column(
                Modifier.widthIn(max = 640.dp).padding(start = 16.dp, end = 16.dp, top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SpeedPanel(state)
                Tabs(tab, state) { tab = it }
                list(Modifier.weight(1f))
            }
        }
    }

    pendingDelete?.let { rec ->
        DeleteDialog(
            title = rec.media.title,
            showFileOption = rec.state is DownloadState.Completed,
            onConfirm = { alsoFile -> onEvent(LibraryEvent.Delete(rec.id, alsoFile)); pendingDelete = null },
            onDismiss = { pendingDelete = null },
        )
    }
    if (state.deleteError != null) {
        Notice(stringResource(R.string.delete_error), stringResource(state.deleteError.messageRes())) { onEvent(LibraryEvent.DismissError) }
    }
    if (nothingToPaste) {
        Notice(stringResource(R.string.paste_none), stringResource(R.string.paste_none_hint)) { nothingToPaste = false }
    }
}

@Composable
private fun Notice(title: String, text: String, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    confirmButton = { TextButton(onDismiss, Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.dismiss)) } },
    title = { Text(title) },
    text = { Text(text) },
)

/** SPEC §9: total speed as the big number, how many are running and waiting, and the 3D gauge for all of them together. */
@Composable
private fun SpeedPanel(state: LibraryUiState) {
    BoxWithConstraints {
        SpeedPanel(state, gaugeWidth(maxWidth, LocalDensity.current.fontScale))
    }
}

@Composable
private fun SpeedPanel(state: LibraryUiState, gauge: Dp?) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(NyxelColors.PanelRaised.copy(alpha = 0.72f))
            .border(1.dp, NyxelColors.PanelBorder, shape).padding(start = 16.dp, top = 12.dp, end = if (gauge != null) 6.dp else 16.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Label(stringResource(R.string.total_speed), stringResource(R.string.total_speed_en))
                BigNumber(formatSpeed(state.totalSpeedBps))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Count(state.runningCount, stringResource(R.string.count_running))
                Count(state.waitingCount, stringResource(R.string.count_waiting))
            }
        }
        if (gauge != null) Gauge3d(gaugeInput(state), Modifier.width(gauge))
    }
}

@Composable
private fun Count(count: Int, label: String) = Row(
    Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(6.dp),
) {
    val color = if (count > 0) NyxelColors.Text else NyxelColors.TextMuted
    Text(label, style = MaterialTheme.typography.bodyMedium, color = NyxelColors.TextMuted)
    Text("$count", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "lnum, tnum"), fontWeight = FontWeight.Bold, color = color)
}

@Composable
private fun Label(zh: String, en: String) =
    BilingualText(zh, en, style = MaterialTheme.typography.labelMedium, color = NyxelColors.TextMuted)

/** Lining figures of equal width: the speed changes twice a second and must not wobble. One line, smaller if it has to be. */
@Composable
private fun BigNumber(text: String) = Text(
    text,
    style = MaterialTheme.typography.headlineLarge.copy(
        lineHeight = 1.15.em, fontWeight = FontWeight.Bold, fontFeatureSettings = "lnum, tnum", brush = NyxelColors.LightGradient,
    ),
    maxLines = 1,
    autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 34.sp, stepSize = 1.sp),
)

@Composable
private fun Tabs(selected: Int, state: LibraryUiState, onSelect: (Int) -> Unit) {
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tab(stringResource(R.string.tab_downloading), state.downloading.size, selected == 0) { onSelect(0) }
        Tab(stringResource(R.string.tab_completed), state.completed.size, selected == 1) { onSelect(1) }
    }
}

@Composable
private fun Tab(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.defaultMinSize(minHeight = MinTouch).clip(CircleShape)
            .then(if (selected) Modifier.background(NyxelColors.MainGradient) else Modifier.border(1.dp, NyxelColors.ControlBorder, CircleShape))
            .selectable(selected, role = Role.Tab, onClick = onClick).padding(horizontal = 20.dp),
        Alignment.Center,
    ) {
        Text(
            if (count > 0) stringResource(R.string.tab_with_count, label, count) else label,
            color = if (selected) Color.White else NyxelColors.TextMuted,
        )
    }
}

@Composable
private fun ItemList(
    tab: Int,
    records: List<DownloadRecord>,
    onEvent: (LibraryEvent) -> Unit,
    onOpen: (String, String?) -> Unit,
    onShare: (String, String?) -> Unit,
    onPaste: () -> Unit,
    thumbnail: suspend (DownloadRecord) -> ByteArray?,
    onDelete: (DownloadRecord) -> Unit,
    modifier: Modifier,
) {
    if (records.isEmpty()) {
        Empty(
            stringResource(if (tab == 0) R.string.empty_downloading else R.string.empty_completed),
            stringResource(if (tab == 0) R.string.empty_downloading_hint else R.string.empty_completed_hint),
            modifier,
        ) { if (tab == 0) PrimaryButton(stringResource(R.string.paste), onPaste) }
        return
    }
    Box(modifier.fillMaxSize()) {
        // The room at the end lets the last item scroll clear of the paste button.
        val end = if (tab == 0) 88.dp else 16.dp
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = end), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(records, key = { it.id.value }) { rec ->
                ItemRow(rec, onEvent, onOpen, onShare, thumbnail, onDelete = { onDelete(rec) }, Modifier.animateItem())
            }
        }
        // Over the list, not above it: it takes no height from the items, whatever the font size.
        if (tab == 0) {
            SecondaryButton(
                stringResource(R.string.paste), onPaste,
                Modifier.align(Alignment.BottomEnd).padding(bottom = 16.dp).background(NyxelColors.PanelRaised, CircleShape),
            )
        }
    }
}

@Composable
private fun Empty(title: String, hint: String, modifier: Modifier, action: @Composable () -> Unit) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(UiR.drawable.nyxel_mark), contentDescription = null, Modifier.size(72.dp), tint = NyxelColors.PanelBorder)
        Text(title, style = MaterialTheme.typography.titleMedium, color = NyxelColors.Text)
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = NyxelColors.TextMuted, textAlign = TextAlign.Center)
        action()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemRow(
    rec: DownloadRecord,
    onEvent: (LibraryEvent) -> Unit,
    onOpen: (String, String?) -> Unit,
    onShare: (String, String?) -> Unit,
    thumbnail: suspend (DownloadRecord) -> ByteArray?,
    onDelete: () -> Unit,
    modifier: Modifier,
) {
    val st = rec.state
    val title = rec.media.title
    val shape = RoundedCornerShape(16.dp)
    val deleteLabel = stringResource(R.string.delete_action)
    val touch = when {
        st is DownloadState.Completed -> Modifier.combinedClickable(
            onClickLabel = stringResource(R.string.open), onLongClickLabel = deleteLabel, onLongClick = onDelete,
        ) { onOpen(st.media.contentUri, rec.mimeHint()) }
        st == DownloadState.Publishing -> Modifier // too late to stop, and done in a moment
        else -> Modifier.combinedClickable(onLongClickLabel = deleteLabel, onLongClick = onDelete) {}
    }
    val actions = itemActions(st)
    // Only a finished item opens when tapped; the others are panels.
    val border = if (st is DownloadState.Completed) NyxelColors.ControlBorder else NyxelColors.PanelBorder
    Column(
        modifier.fillMaxWidth().clip(shape).background(NyxelColors.Panel).border(1.dp, border, shape)
            .then(touch).heightIn(min = 72.dp)
            // The ⋮ button brings its own space at the end; the title needs the width.
            .padding(start = 12.dp, top = 12.dp, end = if (actions.isEmpty()) 12.dp else 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (st.isActive) {
                Ring(st)
            } else {
                // Key on "saved or not": a completed item switches from the site's thumbnail to the saved file's.
                Thumbnail(rec.id.value to (st is DownloadState.Completed), { thumbnail(rec) }, Modifier.size(width = 96.dp, height = 54.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = NyxelColors.Text, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Details(rec)
            }
            if (st.isCancellable) {
                ItemButton(stringResource(R.string.cancel), stringResource(R.string.cancel_cd, title)) { onEvent(LibraryEvent.Cancel(rec.id)) }
            }
            if (actions.isNotEmpty()) {
                ItemMenu(title, actions) { action ->
                    val saved = (st as? DownloadState.Completed)?.media
                    when (action) {
                        ItemAction.OPEN -> saved?.let { onOpen(it.contentUri, rec.mimeHint()) }
                        ItemAction.SHARE -> saved?.let { onShare(it.contentUri, rec.mimeHint()) }
                        ItemAction.DELETE -> onDelete()
                    }
                }
            }
        }
        // Its own line: next to the text, two buttons left the title about six characters wide.
        if (st is DownloadState.Failed) {
            Row(Modifier.align(Alignment.End)) {
                ItemButton(stringResource(R.string.remove), stringResource(R.string.remove_cd, title), NyxelColors.TextMuted) {
                    onEvent(LibraryEvent.Delete(rec.id, alsoFile = false))
                }
                ItemButton(stringResource(R.string.retry), stringResource(R.string.retry_cd, title)) { onEvent(LibraryEvent.Retry(rec.id)) }
            }
        }
    }
}

/** The visible way to what tapping and long-pressing the item do, plus sharing. */
@Composable
private fun ItemMenu(title: String, actions: List<ItemAction>, onAction: (ItemAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }, Modifier.size(MinTouch)) {
            Icon(painterResource(R.drawable.library_more), stringResource(R.string.more_cd, title), tint = NyxelColors.TextMuted)
        }
        DropdownMenu(open, { open = false }) {
            actions.forEach { action ->
                val label = when (action) {
                    ItemAction.OPEN -> R.string.open
                    ItemAction.SHARE -> R.string.share
                    ItemAction.DELETE -> R.string.delete_action
                }
                DropdownMenuItem({ Text(stringResource(label)) }, { open = false; onAction(action) })
            }
        }
    }
}

@Composable
private fun Details(rec: DownloadRecord) {
    when (val st = rec.state) {
        is DownloadState.Completed -> {
            Detail(rec.media.uploader, maxLines = 2)
            val size = formatBytes(st.media.bytes).replace(' ', '\u00A0') // a line break must not part number and unit
            Detail(listOfNotNull(rec.choice.shortLabel(), rec.media.durationSec?.let(::formatDuration), size).joinToString(" · "))
        }
        is DownloadState.Failed -> Detail(stringResource(st.failure.kind.messageRes()), MaterialTheme.colorScheme.error)
        else -> {
            val p = (st as? DownloadState.Running)?.progress
            val percent = if (st is DownloadState.Running) ringFraction(st) else null
            val status = listOfNotNull(
                stringResource(stageStringRes(st)),
                percent?.let { stringResource(R.string.percent, (it * 100).toInt()) },
                p?.etaSec?.takeIf { percent != null }?.let { stringResource(R.string.time_left, formatDuration(it)) },
            )
            Detail(status.joinToString(" · "), NyxelColors.Text)
            Detail(if (percent != null) transferText(p) else rec.choice.shortLabel())
        }
    }
}

/** As many lines as it takes: on a narrow phone with a large font, two still cut off the size and the speed. */
@Composable
private fun Detail(text: String?, color: Color = NyxelColors.TextMuted, maxLines: Int = Int.MAX_VALUE) {
    if (text.isNullOrEmpty()) return
    Text(
        text, color = color, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "lnum, tnum"),
        maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ItemButton(label: String, description: String, color: Color = NyxelColors.Star, onClick: () -> Unit) {
    TextButton(
        onClick,
        Modifier.defaultMinSize(minWidth = MinTouch, minHeight = MinTouch).semantics { contentDescription = description },
    ) { Text(label, color = color) }
}

/** The number is left to the status line next to it, which also has room for "merging" or "waiting". */
@Composable
private fun Ring(state: DownloadState) {
    ProgressRing(ringStage(state), Modifier.padding(horizontal = 4.dp).size(48.dp), ringFraction(state) ?: 0f)
}

@Composable
private fun DeleteDialog(title: String, showFileOption: Boolean, onConfirm: (Boolean) -> Unit, onDismiss: () -> Unit) {
    var alsoFile by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (showFileOption) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = MinTouch).toggleable(alsoFile, role = Role.Checkbox) { alsoFile = it },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(alsoFile, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.delete_also_file))
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ onConfirm(showFileOption && alsoFile) }, Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.delete_confirm)) }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.dialog_cancel)) }
        },
    )
}
