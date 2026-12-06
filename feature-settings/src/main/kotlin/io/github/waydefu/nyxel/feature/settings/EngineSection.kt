package io.github.waydefu.nyxel.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.waydefu.nyxel.core.FailureKind

/** Stateless: (state, onEvent) only, so it can be previewed and driven by fakes. */
@Composable
fun EngineSection(state: EngineUiState, onUpdate: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("下載元件 yt-dlp", style = MaterialTheme.typography.titleMedium)
        Text("版本：" + (state.version ?: if (state.busy) "讀取中…" else "—"))
        state.message?.let { Text(it) }
        state.failure?.let { Text(it.label(), color = MaterialTheme.colorScheme.error) }
        Button(onClick = onUpdate, enabled = !state.busy, modifier = Modifier.heightIn(min = 48.dp)) {
            if (state.busy) CircularProgressIndicator(Modifier.padding(end = 8.dp).heightIn(max = 18.dp))
            Text("更新 yt-dlp")
        }
    }
}

// shortcut: inline text until :ui owns FailureKind.messageRes() (docs/ARCHITECTURE.md §5).
private fun FailureKind.label() = when (this) {
    FailureKind.NETWORK -> "網路中斷，連上後可重試"
    FailureKind.ENGINE_BROKEN -> "下載元件異常"
    else -> "更新失敗（$name）"
}
