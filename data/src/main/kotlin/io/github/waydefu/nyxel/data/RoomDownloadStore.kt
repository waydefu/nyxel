package io.github.waydefu.nyxel.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import io.github.waydefu.nyxel.core.DownloadEvent
import io.github.waydefu.nyxel.core.DownloadId
import io.github.waydefu.nyxel.core.DownloadRecord
import io.github.waydefu.nyxel.core.DownloadState
import io.github.waydefu.nyxel.core.DownloadStore
import io.github.waydefu.nyxel.core.EngineEvent
import io.github.waydefu.nyxel.core.on
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

@Dao
internal abstract class DownloadDao {
    @Query("SELECT * FROM downloads WHERE state NOT IN ('COMPLETED', 'FAILED', 'CANCELLED') ORDER BY createdAtMs ASC")
    abstract fun observeActive(): Flow<List<DownloadRow>>

    @Query("SELECT * FROM downloads WHERE state = 'COMPLETED' ORDER BY createdAtMs DESC")
    abstract fun observeCompleted(): Flow<List<DownloadRow>>

    @Query("SELECT * FROM downloads WHERE state = 'FAILED' ORDER BY createdAtMs DESC")
    abstract fun observeFailed(): Flow<List<DownloadRow>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    abstract suspend fun find(id: String): DownloadRow?

    @Query("SELECT * FROM downloads WHERE state = 'COMPLETED' AND mediaId = :mediaId ORDER BY createdAtMs DESC")
    abstract suspend fun findCompleted(mediaId: String): List<DownloadRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insert(row: DownloadRow)

    @Update
    abstract suspend fun update(row: DownloadRow)

    @Query("DELETE FROM downloads WHERE id = :id")
    abstract suspend fun delete(id: String)

    /** Read, apply [on], write: one transaction. Progress is returned but never written. */
    @Transaction
    open suspend fun apply(id: String, event: DownloadEvent): DownloadState? {
        val row = find(id) ?: return null
        val next = row.toRecord()?.state?.on(event) ?: return null
        if (event !is DownloadEvent.Progressed) update(row.withState(next))
        return next
    }
}

@Database(entities = [DownloadRow::class], version = 1, exportSchema = false)
internal abstract class NyxelDatabase : RoomDatabase() {
    abstract fun downloads(): DownloadDao
}

/** The app must exclude `databases/nyxel.db*` from backup: a restored queue would point at files that are gone. */
class RoomDownloadStore(context: Context) : DownloadStore {
    private val dao = Room.databaseBuilder(context.applicationContext, NyxelDatabase::class.java, "nyxel.db").build().downloads()

    // Progress arrives several times a second, so it lives in memory only; after process death Running becomes Queued anyway.
    private val progress = MutableStateFlow<Map<DownloadId, EngineEvent.Progress>>(emptyMap())

    override fun observeActive(): Flow<List<DownloadRecord>> =
        combine(dao.observeActive(), progress) { rows, live ->
            rows.mapNotNull { it.toRecord() }.map { r ->
                if (r.state is DownloadState.Running) r.copy(state = DownloadState.Running(live[r.id])) else r
            }
        }

    override fun observeCompleted(): Flow<List<DownloadRecord>> = dao.observeCompleted().map { rows -> rows.mapNotNull { it.toRecord() } }

    override fun observeFailed(): Flow<List<DownloadRecord>> = dao.observeFailed().map { rows -> rows.mapNotNull { it.toRecord() } }

    override suspend fun get(id: DownloadId): DownloadRecord? = dao.find(id.value)?.toRecord()?.let { r ->
        if (r.state is DownloadState.Running) r.copy(state = DownloadState.Running(progress.value[r.id])) else r
    }

    override suspend fun insert(record: DownloadRecord) = dao.insert(record.toRow())

    override suspend fun transition(id: DownloadId, event: DownloadEvent): DownloadState? {
        val next = dao.apply(id.value, event) ?: return null
        if (next is DownloadState.Running && next.progress != null) progress.update { it + (id to next.progress!!) }
        else if (next !is DownloadState.Running) progress.update { it - id }
        return next
    }

    override suspend fun findCompleted(mediaId: String): List<DownloadRecord> = dao.findCompleted(mediaId).mapNotNull { it.toRecord() }

    override suspend fun delete(id: DownloadId) {
        dao.delete(id.value)
        progress.update { it - id }
    }
}
