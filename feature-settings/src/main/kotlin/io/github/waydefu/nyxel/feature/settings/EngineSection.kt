package io.github.waydefu.nyxel.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.waydefu.nyxel.ui.NyxelColors
import io.github.waydefu.nyxel.ui.PrimaryButton
import io.github.waydefu.nyxel.ui.messageRes

/** Stateless: (state, onEvent) only, so it can be previewed and driven by fakes. */
@Composable
fun EngineSection(state: EngineUiState, onUpdate: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val version = state.version
            ?: stringResource(if (state.busy) R.string.engine_version_loading else R.string.engine_version_unknown)
        Text(stringResource(R.string.engine_version, version))
        state.notice?.let {
            val text = when (it) {
                is EngineNotice.Updated -> stringResource(R.string.engine_updated, it.from ?: "?", it.to)
                is EngineNotice.UpToDate -> stringResource(R.string.engine_up_to_date, it.version)
            }
            Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = NyxelColors.Star)
        }
        state.failure?.let { Text(stringResource(it.messageRes()), color = MaterialTheme.colorScheme.error) }
        Text(stringResource(R.string.engine_weekly), style = MaterialTheme.typography.bodySmall, color = NyxelColors.TextMuted)
        PrimaryButton(stringResource(R.string.engine_update), onUpdate, busy = state.busy)
    }
}
