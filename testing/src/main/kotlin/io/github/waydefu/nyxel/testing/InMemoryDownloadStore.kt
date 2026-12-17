package io.github.waydefu.nyxel.testing

import io.github.waydefu.nyxel.core.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Applies the real [on] rules. [applied] lists every event that was accepted, in order. */
class InMemoryDownloadStore(initial: List<DownloadRecord> = emptyList()) : DownloadStore {
    private val records = MutableStateFlow(initial)
    private val lock = Mutex()
    val applied = mutableListOf<Pair<DownloadId, DownloadEvent>>()

    val all: List<DownloadRecord> get() = records.value
    fun state(id: DownloadId): DownloadState? = records.value.firstOrNull { it.id == id }?.state

    override fun observeActive(): Flow<List<DownloadRecord>> = records.map { l -> l.filter { it.state.isActive } }
    override fun observeCompleted(): Flow<List<DownloadRecord>> =
        records.map { l -> l.filter { it.state is DownloadState.Completed } }

    override fun observeFailed(): Flow<List<DownloadRecord>> =
        records.map { l -> l.filter { it.state is DownloadState.Failed }.sortedByDescending { it.createdAtMs } }

    override suspend fun get(id: DownloadId) = records.value.firstOrNull { it.id == id }
    override suspend fun insert(record: DownloadRecord) { records.value = records.value + record }

    override suspend fun transition(id: DownloadId, event: DownloadEvent): DownloadState? = lock.withLock {
        val rec = records.value.firstOrNull { it.id == id } ?: return@withLock null
        val next = rec.state.on(event) ?: return@withLock null
        records.value = records.value.map { if (it.id == id) it.copy(state = next) else it }
        applied += id to event
        next
    }

    override suspend fun findCompleted(mediaId: String) =
        records.value.filter { it.state is DownloadState.Completed && it.media.mediaId == mediaId }

    override suspend fun delete(id: DownloadId) { records.value = records.value.filterNot { it.id == id } }
}
