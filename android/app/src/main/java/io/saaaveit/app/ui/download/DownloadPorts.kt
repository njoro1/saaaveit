package io.saaaveit.app.ui.download

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.data.repository.PreferencesRepository
import io.saaaveit.app.engine.MediaEngine

/**
 * Local ports for the actions the Download screen triggers.
 *
 * The frozen Wave-0 contracts give the UI read access to [DownloadRepository]
 * and [PreferencesRepository], but the write-side use cases belong to workstream
 * B (the `domain/usecase` package) and queue control to workstream D (the `work`
 * package). Neither
 * exists while workstream E authors its code, so the ViewModel talks to this
 * small interface instead of importing an unlanded implementation.
 *
 * [RepositoryDownloadJobController] is the compile-safe default built purely
 * from the frozen repository. Workstream D replaces it with a WorkManager-backed
 * implementation; see the workstream E report for the exact contract patch.
 */
interface DownloadJobController {
    /** Snapshot the committed picks into a new queued row; returns its id. */
    suspend fun enqueue(job: DownloadJobEntity): Long

    /** Stop the running job; the worker records `cancelled` leg outcomes. */
    suspend fun cancel(jobId: Long)

    /** Start draining a queue that is waiting but idle (desktop `startQueue`). */
    fun startQueue()
}

/**
 * Default controller that compiles against the frozen contracts alone.
 *
 * `cancel` marks the row cancelled immediately so the UI reflects the user's
 * action; workstream D's worker still owns the authoritative leg outcomes and
 * will overwrite this row when the in-flight leg unwinds.
 */
class RepositoryDownloadJobController(
    private val jobs: DownloadRepository,
) : DownloadJobController {
    override suspend fun enqueue(job: DownloadJobEntity): Long = jobs.enqueue(job)

    override suspend fun cancel(jobId: Long) {
        jobs.getJob(jobId)?.let { job ->
            jobs.update(
                job.copy(
                    state = DownloadJobEntity.STATE_CANCELLED,
                    stage = "",
                ),
            )
        }
    }

    override fun startQueue() {
        // WorkManager unique work "download-queue" drains queued rows on its own.
        // D binds this to an explicit `beginUniqueWork` call; no-op here keeps the
        // UI layer free of a WorkManager/Context dependency.
    }
}

/** Factory so the screen can be hosted before Hilt bindings for A/B land. */
class DownloadViewModelFactory(
    private val engine: MediaEngine,
    private val preferences: PreferencesRepository,
    private val jobs: DownloadRepository,
    private val controller: DownloadJobController = RepositoryDownloadJobController(jobs),
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(DownloadViewModel::class.java)) {
            return DownloadViewModel(engine, preferences, jobs, controller) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
