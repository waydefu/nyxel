package io.github.waydefu.nyxel.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.waydefu.nyxel.core.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/** [ready] is the exported zip, waiting to be handed to the share sheet once; then [LogExportViewModel.consumed]. */
data class ExportUiState(val busy: Boolean = false, val ready: File? = null, val failed: Boolean = false)

class LogExportViewModel(private val log: AppLog) : ViewModel() {
    private val _state = MutableStateFlow(ExportUiState())
    val state: StateFlow<ExportUiState> = _state

    fun export() {
        if (_state.value.busy) return
        _state.value = ExportUiState(busy = true)
        viewModelScope.launch {
            _state.value = try {
                ExportUiState(ready = log.export())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.error(TAG, "log export failed", e)
                ExportUiState(failed = true)
            }
        }
    }

    /** The screen passed [ExportUiState.ready] to the share sheet. */
    fun consumed() = _state.update { it.copy(ready = null) }

    private companion object { const val TAG = "LogExport" }
}
