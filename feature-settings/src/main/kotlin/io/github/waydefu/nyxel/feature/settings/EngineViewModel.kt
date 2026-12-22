package io.github.waydefu.nyxel.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.MediaEngine
import io.github.waydefu.nyxel.core.Outcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the last manual update did. */
sealed interface EngineNotice {
    data class Updated(val from: String?, val to: String) : EngineNotice
    data class UpToDate(val version: String) : EngineNotice
}

data class EngineUiState(
    val version: String? = null,
    val busy: Boolean = false,
    val notice: EngineNotice? = null,
    val failure: FailureKind? = null,
)

class EngineViewModel(private val engine: MediaEngine) : ViewModel() {
    private val _state = MutableStateFlow(EngineUiState(busy = true))
    val state: StateFlow<EngineUiState> = _state

    init { refresh() }

    fun refresh() = run { engine.version().let { r -> fold(r) { copy(version = it, notice = null) } } }

    fun update() = run {
        fold(engine.update()) { u ->
            copy(version = u.to, notice = if (u.changed) EngineNotice.Updated(u.from, u.to) else EngineNotice.UpToDate(u.to))
        }
    }

    private fun run(block: suspend () -> Unit) {
        if (_state.value.busy && _state.value.version != null) return
        _state.update { it.copy(busy = true, failure = null) }
        viewModelScope.launch { block() }
    }

    private fun <T> fold(r: Outcome<T>, ok: EngineUiState.(T) -> EngineUiState) = _state.update { s ->
        when (r) {
            is Outcome.Ok -> s.ok(r.value).copy(busy = false, failure = null)
            is Outcome.Err -> s.copy(busy = false, failure = r.failure.kind, notice = null)
        }
    }
}
