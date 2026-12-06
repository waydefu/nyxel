package io.github.waydefu.nyxel.download

import io.github.waydefu.nyxel.core.*
import io.github.waydefu.nyxel.testing.InMemoryDownloadStore
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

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

    @Test fun reconcileRequeuesThenPumps() = runTest {
        val store = InMemoryDownloadStore(listOf(rec("a", running)))
        var pumped = 0
        DownloadReconciler(store, { emptySet() }, { pumped++ }).reconcile()
        assertEquals(DownloadState.Queued, store.state(DownloadId("a")))
        assertEquals(1, pumped)
    }
}
