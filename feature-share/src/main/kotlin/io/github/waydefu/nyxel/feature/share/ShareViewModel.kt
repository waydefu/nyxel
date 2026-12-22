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
import io.github.waydefu.nyxel.core.isEngineInUse
import io.github.waydefu.nyxel.core.mayNeedEngineUpdate
import io.github.waydefu.nyxel.core.updateBecauseOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface ShareUiState {
    data object Loading : ShareUiState
    /** The site could not be read and a newer yt-dlp may help: updating it, then reading again. */
    data object UpdatingEngine : ShareUiState
    data object Invalid : ShareUiState
    data class Error(val kind: FailureKind, val canRetry: Boolean = false) : ShareUiState
    data class Menu(val info: MediaInfo, val menu: FormatMenu) : ShareUiState
    data class AlreadyDownloaded(val info: MediaInfo, val row: FormatMenu.Row) : ShareUiState
    /** The download is in the queue: close and say so. */
    data object Enqueued : ShareUiState
    /** Close without having done anything. */
    data object Done : ShareUiState
}

class ShareViewModel(private val deps: ShareDependencies, sharedText: String) : ViewModel() {
    private val _state = MutableStateFlow<ShareUiState>(ShareUiState.Loading)
    val state: StateFlow<ShareUiState> = _state

    private val url: SourceUrl? = SourceUrl.parse(sharedText)

    init {
        if (url == null) _state.value = ShareUiState.Invalid else viewModelScope.launch { load(url) }
    }

    private suspend fun load(url: SourceUrl) {
        val result = probe(url)
        _state.value = when (result) {
            is Outcome.Err -> ShareUiState.Error(result.failure.kind, result.failure.retryable)
            is Outcome.Ok -> ShareUiState.Menu(result.value, FormatMenu.build(result.value, deps.settings.settings.first()))
        }
    }

    /** Reads the site; if yt-dlp looks too old for it, updates yt-dlp and reads once more. */
    private suspend fun probe(url: SourceUrl): Outcome<MediaInfo> {
        val first = deps.engine.probe(url)
        if (first !is Outcome.Err || !first.failure.kind.mayNeedEngineUpdate || deps.store.isEngineInUse()) return first
        _state.value = ShareUiState.UpdatingEngine
        val remaining = deps.engine.updateBecauseOf(first.failure)
        if (remaining != null) return Outcome.Err(remaining)
        _state.value = ShareUiState.Loading
        return deps.engine.probe(url)
    }

    fun retry() {
        if (_state.value !is ShareUiState.Error || url == null) return
        _state.value = ShareUiState.Loading
        viewModelScope.launch { load(url) }
    }

    private var picked = false

    fun pick(row: FormatMenu.Row) {
        val info = (_state.value as? ShareUiState.Menu)?.info ?: return
        if (picked) return // a double tap must not download twice; the sheet stays up until the first one is queued
        picked = true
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
        _state.value = ShareUiState.Loading // the button is gone, so it cannot be tapped twice
        viewModelScope.launch { enqueue(s.info, s.row) }
    }

    fun cancel() { _state.value = ShareUiState.Done }

    private suspend fun enqueue(info: MediaInfo, row: FormatMenu.Row) {
        val url = url ?: return
        val snapshot = MediaSnapshot(info.mediaId, info.title, info.uploader, info.thumbnailUrl, info.durationSec, row.estimatedBytes)
        _state.value = try {
            deps.controller.enqueue(DownloadRequest(url, row.choice), snapshot)
            ShareUiState.Enqueued
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            picked = false
            ShareUiState.Error(FailureKind.UNKNOWN, canRetry = true)
        }
    }
}
