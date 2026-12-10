package io.saaaveit.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Room DAO signatures only — no implementations here. Workstream B owns the
 * database class, migrations and the concrete repositories built on these.
 *
 * Ordering is part of the contract: the queue is a single serialised lane, so
 * pending jobs must always come back oldest-first by [DownloadJobEntity.createdAt]
 * then id. The library is always newest-first by [HistoryEntity.whenEpoch].
 */
@Dao
interface DownloadJobDao {
    @Query("SELECT * FROM download_jobs ORDER BY createdAt ASC, id ASC")
    fun observeAll(): Flow<List<DownloadJobEntity>>

    @Query("SELECT * FROM download_jobs WHERE id = :id")
    fun observeById(id: Long): Flow<DownloadJobEntity?>

    @Query("SELECT * FROM download_jobs WHERE id = :id")
    suspend fun getById(id: Long): DownloadJobEntity?

    /** Active rows, oldest first — the input to the single queue worker. */
    @Query(
        "SELECT * FROM download_jobs WHERE state IN ('queued', 'running') " +
            "ORDER BY createdAt ASC, id ASC",
    )
    fun observePending(): Flow<List<DownloadJobEntity>>

    /** One-shot read of the next pending job, used by the worker. */
    @Query(
        "SELECT * FROM download_jobs WHERE state = 'queued' " +
            "ORDER BY createdAt ASC, id ASC LIMIT 1",
    )
    suspend fun nextQueued(): DownloadJobEntity?

    @Query("SELECT * FROM download_jobs WHERE state IN (:states)")
    suspend fun getByStates(states: List<String>): List<DownloadJobEntity>

    @Query("SELECT COUNT(*) FROM download_jobs WHERE state IN ('queued', 'running')")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM download_jobs")
    suspend fun count(): Int

    /** Insert or replace by primary key; retry inserts a brand-new row id. */
    @Upsert
    suspend fun upsert(job: DownloadJobEntity): Long

    @Upsert
    suspend fun upsertAll(jobs: List<DownloadJobEntity>)

    @Delete
    suspend fun delete(job: DownloadJobEntity)

    @Query("DELETE FROM download_jobs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM download_jobs WHERE state IN ('done', 'failed', 'cancelled')")
    suspend fun deleteTerminal()
}

/** DAO for the capped, URI-deduped library history. */
@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY whenEpoch DESC")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE uri = :uri")
    fun observeByUri(uri: String): Flow<HistoryEntity?>

    @Query("SELECT * FROM history WHERE uri = :uri")
    suspend fun getByUri(uri: String): HistoryEntity?

    @Query("SELECT COUNT(*) FROM history")
    fun observeCount(): Flow<Int>

    @Upsert
    suspend fun upsert(entry: HistoryEntity)

    /** Dedupes by URI (the primary key) and updates the timestamp on re-save. */
    @Upsert
    suspend fun upsertAll(entries: List<HistoryEntity>)

    @Delete
    suspend fun delete(entry: HistoryEntity)

    @Query("DELETE FROM history WHERE uri = :uri")
    suspend fun deleteByUri(uri: String)

    @Query("DELETE FROM history")
    suspend fun clear()

    /** Keep the newest 200 rows; called after every insert batch. */
    @Query(
        "DELETE FROM history WHERE uri NOT IN " +
            "(SELECT uri FROM history ORDER BY whenEpoch DESC LIMIT 200)",
    )
    suspend fun trimToCap()
}
