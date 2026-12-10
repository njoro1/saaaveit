package io.saaaveit.app.data.repository

import io.saaaveit.app.data.db.HistoryDao
import io.saaaveit.app.data.db.HistoryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

/**
 * Library history backed by Room.
 *
 * [HistoryEntity.uri] is the primary key, so a repeat save of the same URI is
 * an upsert (dedupe) rather than a second row. The 200-entry cap is enforced
 * after every write batch with the DAO's `trimToCap()`. A process-local mutex
 * makes "write then trim" atomic with respect to other repository calls; the
 * workstream D pipeline serialises downloads anyway.
 */
class RoomHistoryRepository
    @Inject
    constructor(
        private val dao: HistoryDao,
    ) : HistoryRepository {
        private val writeMutex = Mutex()

        override fun observeAll(): Flow<List<HistoryEntity>> = dao.observeAll()

        override suspend fun get(uri: String): HistoryEntity? = dao.getByUri(uri)

        override suspend fun record(entry: HistoryEntity) =
            writeMutex.withLock {
                dao.upsert(entry)
                dao.trimToCap()
            }

        override suspend fun recordAll(entries: List<HistoryEntity>) =
            writeMutex.withLock {
                if (entries.isNotEmpty()) {
                    dao.upsertAll(entries)
                    dao.trimToCap()
                }
            }

        override suspend fun remove(uri: String) {
            dao.deleteByUri(uri)
        }

        override suspend fun clear() {
            dao.clear()
        }
    }
