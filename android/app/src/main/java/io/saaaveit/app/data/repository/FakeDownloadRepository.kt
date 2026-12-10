package io.saaaveit.app.data.repository

import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.staging.StagingRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * In-memory queue used by workstreams D/E/F and by data-layer tests.
 *
 * It obeys the same ordering, duplicate-key and "fresh id on enqueue" rules as
 * [RoomDownloadRepository], so a test written against the fake asserts the
 * behaviour the real repository will have. No database, emulator or device is
 * involved. Staging is tracked as names only — no files are created.
 */
class FakeDownloadRepository(
    initialJobs: List<DownloadJobEntity> = emptyList(),
) : DownloadRepository, StagingRepository {
    private val lock = Mutex()
    private val jobs = mutableListOf<DownloadJobEntity>()
    private val stagedNames = mutableMapOf<Long, MutableList<String>>()
    private val _jobs = MutableStateFlow<List<DownloadJobEntity>>(emptyList())
    private var nextId = 1L

    init {
        initialJobs.forEach { job ->
            val id = if (job.id == 0L) nextId++ else job.id
            jobs += job.copy(id = id)
            if (id >= nextId) nextId = id + 1
        }
        publish()
    }

    override fun observeJobs(): Flow<List<DownloadJobEntity>> = _jobs.asStateFlow()

    override fun observeJob(id: Long): Flow<DownloadJobEntity?> = _jobs.map { list -> list.firstOrNull { it.id == id } }

    override suspend fun getJob(id: Long): DownloadJobEntity? = _jobs.value.firstOrNull { it.id == id }

    override suspend fun enqueue(job: DownloadJobEntity): Long =
        lock.withLock {
            val id = nextId++
            val now = System.currentTimeMillis()
            jobs +=
                job.copy(
                    id = id,
                    createdAt = if (job.createdAt == 0L) now else job.createdAt,
                )
            publish()
            id
        }

    override suspend fun update(job: DownloadJobEntity) =
        lock.withLock {
            val index = jobs.indexOfFirst { it.id == job.id }
            if (index >= 0) jobs[index] = job else jobs += job
            publish()
        }

    override suspend fun delete(id: Long) =
        lock.withLock {
            jobs.removeAll { it.id == id }
            stagedNames.remove(id)
            publish()
        }

    override suspend fun nextQueued(): DownloadJobEntity? = _jobs.value.firstOrNull { it.state == DownloadJobEntity.STATE_QUEUED }

    override fun observePendingCount(): Flow<Int> =
        _jobs.map { list ->
            list.count { it.state in DownloadJobEntity.ACTIVE_STATES }
        }

    override suspend fun findActiveDuplicate(
        videoIdOrUrl: String,
        formatSelector: String,
        subtitleLang: String,
    ): DownloadJobEntity? {
        val key = listOf(videoIdOrUrl, formatSelector, subtitleLang).joinToString(separator = "|")
        return _jobs.value.firstOrNull { job ->
            job.state in DownloadJobEntity.ACTIVE_STATES &&
                DownloadJobEntity.duplicateKey(job) == key
        }
    }

    // ---- StagingRepository (in-memory bookkeeping only) --------------------

    override fun stagingDir(jobId: Long): File = File(STAGING_ROOT, jobId.toString())

    override fun prepareStaging(jobId: Long): File {
        stagedNames[jobId] = mutableListOf()
        return stagingDir(jobId)
    }

    override fun stagedPath(
        jobId: Long,
        fileName: String,
    ): File {
        val names = stagedNames.getOrPut(jobId) { mutableListOf() }
        if (fileName !in names) names += fileName
        return File(stagingDir(jobId), fileName)
    }

    override fun stagedFiles(jobId: Long): List<File> = stagedNames[jobId].orEmpty().sorted().map { File(stagingDir(jobId), it) }

    override fun discardStaging(jobId: Long) {
        stagedNames.remove(jobId)
    }

    // ---- Test controls -----------------------------------------------------

    /** Immutable snapshot in queue order (createdAt, then id). */
    fun snapshot(): List<DownloadJobEntity> = _jobs.value

    /** Replace the whole queue, useful for arranging a specific test state. */
    suspend fun replaceAll(newJobs: List<DownloadJobEntity>) =
        lock.withLock {
            jobs.clear()
            jobs.addAll(newJobs)
            stagedNames.clear()
            newJobs.forEach { if (it.id >= nextId) nextId = it.id + 1 }
            publish()
        }

    private fun publish() {
        _jobs.value = jobs.sortedWith(compareBy<DownloadJobEntity> { it.createdAt }.thenBy { it.id })
    }

    companion object {
        private val STAGING_ROOT = File(System.getProperty("java.io.tmpdir"), "saaaveit-fake-staging")
    }
}
