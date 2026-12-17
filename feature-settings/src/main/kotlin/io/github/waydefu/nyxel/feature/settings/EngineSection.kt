package io.github.waydefu.nyxel.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.waydefu.nyxel.ui.NyxelColors
import io.github.waydefu.nyxel.ui.messageRes

/** Stateless: (state, onEvent) only, so it can be previewed and driven by fakes. */
@Composable
fun EngineSection(state: EngineUiState, onUpdate: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val version = state.version
            ?: stringResource(if (state.busy) R.string.engine_version_loading else R.string.engine_version_unknown)
        Text(stringResource(R.string.engine_version, version))
        state.message?.let { Text(it) }
        state.failure?.let { Text(stringResource(it.messageRes()), color = MaterialTheme.colorScheme.error) }
        Text(stringResource(R.string.engine_weekly), style = MaterialTheme.typography.bodySmall, color = NyxelColors.TextMuted)
        Button(onClick = onUpdate, enabled = !state.busy, modifier = Modifier.heightIn(min = 48.dp)) {
            if (state.busy) CircularProgressIndicator(Modifier.padding(end = 8.dp).size(18.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.engine_update))
        }
    }
}
