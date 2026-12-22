package io.github.waydefu.nyxel.feature.library

import io.github.waydefu.nyxel.core.*
import io.github.waydefu.nyxel.testing.InMemoryDownloadStore
import io.github.waydefu.nyxel.ui.RingStage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

private fun prog(speed: Long?, stage: Stage = Stage.DOWNLOADING, f: Float? = 0.5f) =
    EngineEvent.Progress(stage, f, 50, 100, speed, null)

private fun rec(id: String, state: DownloadState, at: Long = 0) = DownloadRecord(
    DownloadId(id), SourceUrl.parse("https://example.com/$id")!!, FormatChoice.Video(1080, 30, false),
    MediaSnapshot(id, "T$id", null, null, null, null), state, at,
)

private class Lib(var result: Outcome<Unit> = Outcome.Ok(Unit)) : MediaLibrary {
    val deleted = mutableListOf<SavedMedia>()
    override suspend fun publish(file: java.io.File, meta: PublishMeta): Outcome<SavedMedia> = error("unused")
    override suspend fun delete(media: SavedMedia): Outcome<Unit> { deleted += media; return result }
}

private class Ctl : DownloadController {
    val calls = mutableListOf<String>()
    override suspend fun enqueue(request: DownloadRequest, media: MediaSnapshot): DownloadId = error("unused")
    override suspend fun retry(id: DownloadId) { calls += "retry ${id.value}" }
    override suspend fun cancel(id: DownloadId) { calls += "cancel ${id.value}" }
    override suspend fun remove(id: DownloadId) { calls += "remove ${id.value}" }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryTest {
    private val saved = SavedMedia("content://m/1", "a.mp4", 10)
    private val fail = Failure(FailureKind.NETWORK, null, true)
    private val lib = Lib()
    private val ctl = Ctl()

    @BeforeEach fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @AfterEach fun tearDown() = Dispatchers.resetMain()

    private fun vm(store: InMemoryDownloadStore) = LibraryViewModel(object : LibraryDependencies {
        override val store = store
        override val controller = ctl
        override val library = lib
    }).also { it.state.onEach { }.launchIn(kotlinx.coroutines.CoroutineScope(Dispatchers.Main)) }

    @Test fun buildPutsFailedAfterActiveAndSumsSpeed() {
        val s = buildLibraryState(
            active = listOf(
                rec("a", DownloadState.Running(prog(1_000))), rec("b", DownloadState.Running(prog(null))),
                rec("c", DownloadState.Queued), rec("d", DownloadState.Waiting), rec("e", DownloadState.Paused),
            ),
            failed = listOf(rec("f", DownloadState.Failed(fail))),
            completed = listOf(rec("g", DownloadState.Completed(saved))),
        )
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), s.downloading.map { it.id.value })
        assertEquals(listOf("g"), s.completed.map { it.id.value })
        assertEquals(1_000L, s.totalSpeedBps)
        assertEquals(2, s.runningCount)
        assertEquals(3, s.waitingCount)
    }

    @Test fun viewModelMergesStoreFlowsFailedNewestLast() = runTest {
        val store = InMemoryDownloadStore(listOf(
            rec("old", DownloadState.Failed(fail), at = 1), rec("new", DownloadState.Failed(fail), at = 2),
            rec("q", DownloadState.Queued, at = 3),
        ))
        assertEquals(listOf("q", "new", "old"), vm(store).state.value.downloading.map { it.id.value })
    }

    @Test fun retryAndCancelDelegate() = runTest {
        val v = vm(InMemoryDownloadStore())
        v.onEvent(LibraryEvent.Retry(DownloadId("x")))
        v.onEvent(LibraryEvent.Cancel(DownloadId("y")))
        assertEquals(listOf("retry x", "cancel y"), ctl.calls)
    }

    @Test fun deleteWithFileOkDeletesRecord() = runTest {
        val store = InMemoryDownloadStore(listOf(rec("a", DownloadState.Completed(saved))))
        val v = vm(store)
        v.onEvent(LibraryEvent.Delete(DownloadId("a"), alsoFile = true))
        assertEquals(listOf(saved), lib.deleted)
        assertEquals(listOf("remove a"), ctl.calls)
    }

    @Test fun deleteWithFileErrKeepsRecordAndShowsError() = runTest {
        lib.result = Outcome.Err(Failure(FailureKind.STORAGE_DENIED, null, false))
        val store = InMemoryDownloadStore(listOf(rec("a", DownloadState.Completed(saved))))
        val v = vm(store)
        v.onEvent(LibraryEvent.Delete(DownloadId("a"), alsoFile = true))
        assertTrue(ctl.calls.isEmpty())
        assertEquals(FailureKind.STORAGE_DENIED, v.state.value.deleteError)
        v.onEvent(LibraryEvent.DismissError)
        assertNull(v.state.value.deleteError)
    }

    @Test fun deleteWithoutFileLeavesFile() = runTest {
        val store = InMemoryDownloadStore(listOf(rec("a", DownloadState.Completed(saved))))
        vm(store).onEvent(LibraryEvent.Delete(DownloadId("a"), alsoFile = false))
        assertTrue(lib.deleted.isEmpty())
        assertEquals(listOf("remove a"), ctl.calls)
    }

    @Test fun speedFormatting() {
        assertEquals("—", formatSpeed(0))
        assertEquals("3.4 MB/s", formatSpeed(3_565_158))
        assertEquals("512 B/s", formatSpeed(512))
        assertEquals("1.5 KB", formatBytes(1536))
    }

    @Test fun stageText() {
        assertEquals(R.string.stage_downloading, stageStringRes(DownloadState.Running(null)))
        assertEquals(R.string.stage_merging, stageStringRes(DownloadState.Running(prog(1, Stage.MERGING))))
        assertEquals(R.string.stage_converting, stageStringRes(DownloadState.Running(prog(1, Stage.CONVERTING))))
        assertEquals(R.string.stage_embedding, stageStringRes(DownloadState.Running(prog(1, Stage.EMBEDDING))))
        assertEquals(R.string.stage_updating_engine, stageStringRes(DownloadState.Running(prog(1, Stage.UPDATING_ENGINE))))
        assertEquals(R.string.stage_waiting, stageStringRes(DownloadState.Waiting))
        assertEquals(R.string.stage_queued, stageStringRes(DownloadState.Queued))
        assertEquals(R.string.stage_paused, stageStringRes(DownloadState.Paused))
    }

    @Test fun ringFractionRules() {
        assertEquals(0f, ringFraction(DownloadState.Queued))
        assertEquals(0.5f, ringFraction(DownloadState.Running(prog(1, f = 0.5f))))
        assertEquals(0.5f, ringFraction(DownloadState.Running(prog(1, f = null))))
        assertEquals(0f, ringFraction(DownloadState.Paused))
        // Busy without a known end: the ring turns instead of standing at 0 %.
        for (s in listOf(DownloadState.Running(null), DownloadState.Running(prog(1, Stage.MERGING)), DownloadState.Publishing)) {
            assertNull(ringFraction(s))
        }
    }

    @Test fun ringStagePerState() {
        fun running(stage: Stage, f: Float? = 0.5f) = DownloadState.Running(prog(1, stage, f))
        assertEquals(RingStage.WAITING, ringStage(DownloadState.Queued))
        assertEquals(RingStage.WAITING, ringStage(DownloadState.Waiting))
        assertEquals(RingStage.PAUSED, ringStage(DownloadState.Paused))
        assertEquals(RingStage.DOWNLOADING, ringStage(running(Stage.DOWNLOADING)))
        assertEquals(RingStage.PROCESSING, ringStage(running(Stage.MERGING)))
        assertEquals(RingStage.PROCESSING, ringStage(running(Stage.CONVERTING)))
        assertEquals(RingStage.PROCESSING, ringStage(running(Stage.EMBEDDING)))
        assertEquals(RingStage.SAVING, ringStage(DownloadState.Publishing))
        // Nobody knows how far: just started, no size from the site, updating yt-dlp.
        assertEquals(RingStage.UNKNOWN, ringStage(DownloadState.Running(null)))
        assertEquals(RingStage.UNKNOWN, ringStage(DownloadState.Running(prog(1, f = null).copy(bytesTotal = null))))
        assertEquals(RingStage.UNKNOWN, ringStage(running(Stage.UPDATING_ENGINE)))
    }

    @Test fun menuOffersOnlyWhatWorks() {
        assertEquals(listOf(ItemAction.OPEN, ItemAction.SHARE, ItemAction.DELETE), itemActions(DownloadState.Completed(saved)))
        assertEquals(listOf(ItemAction.DELETE), itemActions(DownloadState.Failed(fail)))
        for (s in listOf(DownloadState.Queued, DownloadState.Waiting, DownloadState.Running(null), DownloadState.Paused, DownloadState.Publishing)) {
            assertTrue(itemActions(s).isEmpty())
        }
    }

    @Test fun pastedLinkIsTheFirstOne() {
        assertEquals("https://youtu.be/a", pastedLink(listOf("https://youtu.be/a"))?.value)
        assertEquals("https://youtu.be/a", pastedLink(listOf(null, "看這個 https://youtu.be/a 很好笑", "https://youtu.be/b"))?.value)
        // Entries stay apart: the end of one does not become part of the next one's link.
        assertEquals("https://youtu.be/a", pastedLink(listOf("https://youtu.be/a", "b"))?.value)
        assertNull(pastedLink(listOf("沒有網址", "content://media/1", null)))
        assertNull(pastedLink(emptyList()))
    }

    @Test fun transferTextLeavesOutTheUnknown() {
        assertEquals("50 B / 100 B · 1.5 KB/s", transferText(prog(1536)))
        assertEquals("50 B / 100 B", transferText(prog(null)))
        assertEquals("50 B", transferText(prog(0).copy(bytesTotal = null)))
        assertEquals("", transferText(null))
    }

    @Test fun shortLabels() {
        assertEquals("1080p60 HDR", FormatChoice.Video(1080, 60, true).shortLabel())
        assertEquals("720p", FormatChoice.Video(720, 30, false).shortLabel())
        assertEquals("MP3 320", FormatChoice.Audio(AudioPreset.MP3_320).shortLabel())
        assertEquals("0:42", formatDuration(42))
        assertEquals("1:02:03", formatDuration(3723))
    }
}
