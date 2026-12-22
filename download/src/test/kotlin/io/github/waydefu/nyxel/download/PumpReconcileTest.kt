package io.github.waydefu.nyxel.download

import io.github.waydefu.nyxel.core.*
import io.github.waydefu.nyxel.testing.InMemoryDownloadStore
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PumpReconcileTest {
    private val running = DownloadState.Running()

    @Test fun twoRunningOneWaiting() {
        val rs = listOf(rec("a", running, 1), rec("b", running, 2), rec("c", DownloadState.Queued, 3))
        assertEquals(emptyList<String>(), pumpPlan(rs, 2))
    }

    @Test fun oldestQueuedFillsFreeSlots() {
        val rs = listOf(rec("c", DownloadState.Queued, 3), rec("a", running, 1), rec("b", DownloadState.Queued, 2), rec("d", DownloadState.Queued, 4))
        assertEquals(listOf("download-b"), pumpPlan(rs, 2))
        assertEquals(listOf("download-b", "download-c", "download-d"), pumpPlan(rs, 4))
    }

    @Test fun interruptedOnlyForRunningOrPublishingWithoutWork() {
        val rs = listOf(
            rec("a", running), rec("b", running), rec("c", DownloadState.Publishing),
            rec("d", DownloadState.Queued), rec("e", DownloadState.Paused),
        )
        assertEquals(listOf("a", "c"), interruptedIds(rs, setOf("download-b")).map { it.value })
    }

    @Test fun reconcileRequeuesThenPumps(@TempDir tmp: File) = runTest {
        val store = InMemoryDownloadStore(listOf(rec("a", running)))
        var pumped = 0
        DownloadReconciler(store, WorkDirs(tmp), { emptySet() }, { pumped++ }).reconcile()
        assertEquals(DownloadState.Queued, store.state(DownloadId("a")))
        assertEquals(1, pumped)
    }

    @Test fun reconcileSweepsPartialFilesNobodyCanResume(@TempDir tmp: File) = runTest {
        val states = mapOf(
            "failed" to DownloadState.Failed(Failure(FailureKind.NETWORK, null, true)), "queued" to DownloadState.Queued,
            "running" to running, "cancelled" to DownloadState.Cancelled,
            "completed" to DownloadState.Completed(SavedMedia("content://x", "x", 1)),
        )
        for (id in states.keys + "removed") File(tmp, "$id/v.mp4.part").apply { parentFile!!.mkdirs(); writeText("x") }
        DownloadReconciler(InMemoryDownloadStore(states.map { rec(it.key, it.value) }), WorkDirs(tmp), { emptySet() }) {}.reconcile()
        assertEquals(setOf("failed", "queued", "running"), tmp.list()!!.toSet())
    }

    @Test fun freeSpaceIsReadBeforeTheDirectoryExists(@TempDir tmp: File) {
        assertEquals(tmp.usableSpace / GB, WorkDirs(File(tmp, "not/yet")).freeBytes() / GB)
    }

    private companion object { const val GB = 1L shl 30 }
}
