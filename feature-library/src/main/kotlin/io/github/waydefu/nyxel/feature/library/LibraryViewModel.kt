package io.github.waydefu.nyxel.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.waydefu.nyxel.core.DownloadId
import io.github.waydefu.nyxel.core.DownloadRecord
import io.github.waydefu.nyxel.core.DownloadState
import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.Outcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(private val deps: LibraryDependencies) : ViewModel() {
    private val deleteError = MutableStateFlow<FailureKind?>(null)

    val state: StateFlow<LibraryUiState> = combine(
        deps.store.observeActive(), deps.store.observeFailed(), deps.store.observeCompleted(), deleteError,
        ::buildLibraryState,
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun onEvent(event: LibraryEvent) {
        when (event) {
            is LibraryEvent.Retry -> viewModelScope.launch { deps.controller.retry(event.id) }
            is LibraryEvent.Cancel -> viewModelScope.launch { deps.controller.cancel(event.id) }
            is LibraryEvent.Delete -> viewModelScope.launch { delete(event.id, event.alsoFile) }
            LibraryEvent.DismissError -> deleteError.value = null
        }
    }

    /** Saved files use the system thumbnail (offline); otherwise, or when it has none (audio), the site's. */
    suspend fun thumbnail(rec: DownloadRecord): ByteArray? {
        val saved = (rec.state as? DownloadState.Completed)?.media
        return saved?.let { deps.thumbnails.fromMedia(it.contentUri) } ?: rec.media.thumbnailUrl?.let { deps.thumbnails.fromUrl(it) }
    }

    private suspend fun delete(id: DownloadId, alsoFile: Boolean) {
        val done = (deps.store.get(id)?.state as? DownloadState.Completed)?.media
        if (alsoFile && done != null) {
            val result = deps.library.delete(done)
            if (result is Outcome.Err) { deleteError.value = result.failure.kind; return }
        }
        deps.controller.remove(id)
    }

    companion object {
        fun factory(deps: LibraryDependencies) = viewModelFactory { initializer { LibraryViewModel(deps) } }
    }
}
