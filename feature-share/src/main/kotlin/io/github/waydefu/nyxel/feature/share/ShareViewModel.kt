package io.github.waydefu.nyxel.feature.share

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.waydefu.nyxel.core.DownloadRequest
import io.github.waydefu.nyxel.core.FailureKind
import io.github.waydefu.nyxel.core.FormatChoice
import io.github.waydefu.nyxel.core.MediaInfo
import io.github.waydefu.nyxel.core.MediaKind
import io.github.waydefu.nyxel.core.MediaSnapshot
import io.github.waydefu.nyxel.core.Outcome
import io.github.waydefu.nyxel.core.SourceUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface ShareUiState {
    data object Loading : ShareUiState
    data object Invalid : ShareUiState
    data class Error(val kind: FailureKind) : ShareUiState
    data class Menu(val info: MediaInfo, val menu: FormatMenu) : ShareUiState
    data class AlreadyDownloaded(val info: MediaInfo, val row: FormatMenu.Row) : ShareUiState
    data object Done : ShareUiState
}

class ShareViewModel(private val deps: ShareDependencies, sharedText: String) : ViewModel() {
    private val _state = MutableStateFlow<ShareUiState>(ShareUiState.Loading)
    val state: StateFlow<ShareUiState> = _state

    private val url: SourceUrl? = SourceUrl.parse(sharedText)
    private var info: MediaInfo? = null

    init {
        if (url == null) _state.value = ShareUiState.Invalid else viewModelScope.launch { probe(url) }
    }

    private suspend fun probe(url: SourceUrl) {
        when (val r = deps.engine.probe(url)) {
            is Outcome.Err -> _state.value = ShareUiState.Error(r.failure.kind)
            is Outcome.Ok -> {
                info = r.value
                _state.value = ShareUiState.Menu(r.value, FormatMenu.build(r.value, deps.settings.settings.first()))
            }
        }
    }

    fun pick(row: FormatMenu.Row) {
        val info = info ?: return
        viewModelScope.launch {
            val c = row.choice
            deps.settings.update {
                when (c) {
                    is FormatChoice.Video -> it.copy(lastKind = MediaKind.VIDEO, lastVideo = c)
                    is FormatChoice.Audio -> it.copy(lastKind = MediaKind.AUDIO, lastAudio = c.preset)
                }
            }
            if (deps.store.findCompleted(info.mediaId).isNotEmpty()) {
                _state.value = ShareUiState.AlreadyDownloaded(info, row)
            } else {
                enqueue(info, row)
            }
        }
    }

    fun downloadAgain() {
        val s = _state.value as? ShareUiState.AlreadyDownloaded ?: return
        viewModelScope.launch { enqueue(s.info, s.row) }
    }

    fun cancel() { _state.value = ShareUiState.Done }

    private suspend fun enqueue(info: MediaInfo, row: FormatMenu.Row) {
        val url = url ?: return
        val snapshot = MediaSnapshot(info.mediaId, info.title, info.uploader, info.thumbnailUrl, info.durationSec, row.estimatedBytes)
        _state.value = try {
            deps.controller.enqueue(DownloadRequest(url, row.choice), snapshot)
            ShareUiState.Done
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ShareUiState.Error(FailureKind.UNKNOWN)
        }
    }
}
