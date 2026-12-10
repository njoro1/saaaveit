package io.saaaveit.app.data.repository

import io.saaaveit.app.data.db.DownloadJobDao
import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.staging.StagingRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/**
 * Room-backed queue. The DAO's ordered queries are the single serialised lane:
 * `nextQueued()` returns oldest-first by createdAt then id, and all observers
 * are Flow so a leg update propagates to the UI immediately.
 *
 * Staging bookkeeping rides along through [StagingRepository] delegation: the
 * pipeline workstream gets one injected object for both queue state and
 * per-job filesystem directories, without changing the frozen interface.
 */
class RoomDownloadRepository
    @Inject
    constructor(
        private val dao: DownloadJobDao,
        staging: StagingRepository,
    ) : DownloadRepository, StagingRepository by staging {
        override fun observeJobs(): Flow<List<DownloadJobEntity>> = dao.observeAll()

        override fun observeJob(id: Long): Flow<DownloadJobEntity?> = dao.observeById(id)

        override suspend fun getJob(id: Long): DownloadJobEntity? = dao.getById(id)

        override suspend fun enqueue(job: DownloadJobEntity): Long {
            val now = System.currentTimeMillis()
            val fresh =
                job.copy(
                    id = 0L,
                    createdAt = if (job.createdAt == 0L) now else job.createdAt,
                )
            return dao.upsert(fresh)
        }

        override suspend fun update(job: DownloadJobEntity) {
            dao.upsert(job)
        }

        override suspend fun delete(id: Long) {
            dao.deleteById(id)
        }

        override suspend fun nextQueued(): DownloadJobEntity? = dao.nextQueued()

        override fun observePendingCount(): Flow<Int> = dao.observePendingCount()

        override suspend fun findActiveDuplicate(
            videoIdOrUrl: String,
            formatSelector: String,
            subtitleLang: String,
        ): DownloadJobEntity? {
            val key = listOf(videoIdOrUrl, formatSelector, subtitleLang).joinToString(separator = "|")
            return dao.getByStates(DownloadJobEntity.ACTIVE_STATES)
                .sortedBy { it.createdAt }
                .firstOrNull { DownloadJobEntity.duplicateKey(it) == key }
        }

        /** Terminal rows are kept for retry/history; this is an explicit cleanup. */
        suspend fun deleteTerminal() = dao.deleteTerminal()

        /** Exposed for the pipeline's "what did I already stage" check. */
        fun observePendingJobs(): Flow<List<DownloadJobEntity>> = dao.observePending()
    }
