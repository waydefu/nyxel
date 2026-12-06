package io.github.waydefu.nyxel.download

import io.github.waydefu.nyxel.core.*

fun rec(id: String, state: DownloadState, at: Long = 0) = DownloadRecord(
    DownloadId(id), SourceUrl.parse("https://example.com/v")!!, FormatChoice.Video(1080, 30, false),
    MediaSnapshot("m-$id", "Title $id", null, null, null, null), state, at,
)

fun prog(stage: Stage = Stage.DOWNLOADING, f: Float? = 0.5f, done: Long? = null, total: Long? = null) =
    EngineEvent.Progress(stage, f, done, total, null, null)
