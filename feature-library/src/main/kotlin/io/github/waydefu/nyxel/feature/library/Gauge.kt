package io.github.waydefu.nyxel.feature.library

import io.github.waydefu.nyxel.core.DownloadState
import io.github.waydefu.nyxel.core.Stage
import io.github.waydefu.nyxel.ui.GaugeInput

/**
 * All downloads as one gauge: the ring is the mean of what is under way, where a file that only has to be merged or saved
 * counts as fetched. What waits does not pull it down; failed ones are not under way.
 */
internal fun gaugeInput(state: LibraryUiState): GaugeInput {
    var sum = 0f
    var downloading = 0
    var finishing = 0
    for (record in state.downloading) {
        val s = record.state
        val stage = (s as? DownloadState.Running)?.progress?.stage
        when {
            s == DownloadState.Publishing || stage == Stage.MERGING || stage == Stage.CONVERTING || stage == Stage.EMBEDDING -> {
                finishing++
                sum += 1f
            }
            s is DownloadState.Running -> {
                downloading++
                sum += ringFraction(s) ?: 0f
            }
            else -> Unit
        }
    }
    val count = downloading + finishing
    return GaugeInput(
        fraction = if (count > 0) sum / count else 0f,
        speedBps = state.totalSpeedBps,
        downloading = downloading,
        finishing = finishing,
        waiting = state.waitingCount,
        finished = state.completed.size,
    )
}
