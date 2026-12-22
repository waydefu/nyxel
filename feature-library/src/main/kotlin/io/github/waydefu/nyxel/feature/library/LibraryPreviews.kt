package io.github.waydefu.nyxel.feature.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import io.github.waydefu.nyxel.core.*
import io.github.waydefu.nyxel.ui.NyxelTheme

private fun rec(id: String, state: DownloadState) = DownloadRecord(
    DownloadId(id), SourceUrl.parse("https://example.com/$id")!!, FormatChoice.Audio(AudioPreset.M4A_AAC),
    MediaSnapshot(id, "範例影片 $id", "頻道", null, 120, 50_000_000), state, 0,
)
private fun prog(stage: Stage, f: Float) = EngineEvent.Progress(stage, f, (f * 50_000_000).toLong(), 50_000_000, 3_400_000, 20)

@Preview @Composable private fun EmptyPreview() = NyxelTheme { LibraryScreen(LibraryUiState(), {}, { _, _ -> }, { _, _ -> }, { true }) }

@Preview @Composable private fun DownloadingPreview() = NyxelTheme {
    val failure = Failure(FailureKind.NETWORK, null, true)
    LibraryScreen(
        buildLibraryState(
            active = listOf(
                rec("1", DownloadState.Running(prog(Stage.DOWNLOADING, 0.42f))),
                rec("2", DownloadState.Running(prog(Stage.MERGING, 0.9f))),
                rec("3", DownloadState.Queued), rec("4", DownloadState.Waiting), rec("5", DownloadState.Paused), rec("7", DownloadState.Publishing),
            ),
            failed = listOf(rec("6", DownloadState.Failed(failure))),
            completed = emptyList(),
        ),
        {}, { _, _ -> }, { _, _ -> }, { true },
    )
}

@Preview @Composable private fun CompletedPreview() = NyxelTheme {
    LibraryScreen(
        buildLibraryState(emptyList(), emptyList(), listOf(rec("1", DownloadState.Completed(SavedMedia("content://x/1", "a.m4a", 12_345_678))))),
        {}, { _, _ -> }, { _, _ -> }, { true },
    )
}
