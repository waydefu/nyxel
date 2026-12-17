package io.github.waydefu.nyxel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.waydefu.nyxel.ui.NyxelColors
import io.github.waydefu.nyxel.ui.NyxelTheme
import java.io.File

/**
 * Stateless settings page (docs/ARCHITECTURE.md §6). [onShare] receives the exported log zip once; `:app` turns it into
 * a share sheet (FileProvider lives there), then [onShared] clears it.
 */
@Composable
fun SettingsScreen(
    engine: EngineUiState,
    onUpdate: () -> Unit,
    export: ExportUiState,
    onExport: () -> Unit,
    onShare: (File) -> Unit,
    onShared: () -> Unit,
    appVersion: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(export.ready) {
        export.ready?.let { onShare(it); onShared() }
    }
    Column(
        modifier.fillMaxSize().background(NyxelColors.Background).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val backCd = stringResource(R.string.settings_back_cd)
            TextButton(onBack, Modifier.heightIn(min = 48.dp).semantics { contentDescription = backCd }) {
                Text("‹ " + stringResource(R.string.settings_back), color = NyxelColors.TextMuted)
            }
            Title(stringResource(R.string.settings_title), stringResource(R.string.settings_title_en), MaterialTheme.typography.titleLarge)
        }
        Panel(stringResource(R.string.engine_title), stringResource(R.string.engine_title_en)) {
            EngineSection(engine, onUpdate)
        }
        Panel(stringResource(R.string.log_title), stringResource(R.string.log_title_en)) {
            Text(stringResource(R.string.log_description), style = MaterialTheme.typography.bodySmall, color = NyxelColors.TextMuted)
            if (export.failed) Text(stringResource(R.string.log_export_failed), color = MaterialTheme.colorScheme.error)
            OutlinedButton(onExport, enabled = !export.busy, modifier = Modifier.heightIn(min = 48.dp)) {
                if (export.busy) CircularProgressIndicator(Modifier.padding(end = 8.dp).size(18.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.log_export))
            }
        }
        Panel(stringResource(R.string.about_title), stringResource(R.string.about_title_en)) {
            Text(stringResource(R.string.about_version, appVersion), color = NyxelColors.TextMuted)
        }
    }
}

private val PanelShape = RoundedCornerShape(20.dp)

@Composable
private fun Panel(zh: String, en: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(NyxelColors.Panel, PanelShape).border(1.dp, NyxelColors.PanelBorder, PanelShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Title(zh, en, MaterialTheme.typography.titleMedium)
        content()
    }
}

/** SPEC §9: field names in Chinese with the English in italics, e.g. 「字幕 *Subtitle*」. */
@Composable
private fun Title(zh: String, en: String, style: androidx.compose.ui.text.TextStyle) = Text(
    buildAnnotatedString {
        append(zh)
        append(' ')
        withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = NyxelColors.TextMuted)) { append(en) }
    },
    style = style,
    modifier = Modifier.semantics { heading() },
)

@Preview @Composable private fun SettingsPreview() = NyxelTheme {
    SettingsScreen(
        EngineUiState(version = "2026.12.06", message = "已是最新版 2026.12.06"), {},
        ExportUiState(), {}, {}, {}, "0.1.0", {},
    )
}
