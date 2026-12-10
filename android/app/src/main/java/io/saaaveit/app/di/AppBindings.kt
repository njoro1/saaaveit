package io.saaaveit.app.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.ui.download.DownloadJobController
import io.saaaveit.app.work.DownloadQueueScheduler
import io.saaaveit.app.work.QueueUseCases
import javax.inject.Singleton

/**
 * Adapter from the work-facing queue contract to E's screen-facing controller.
 * Cancelling by id collapses to the unique `download-queue` work; the app runs
 * one job at a time, so there is only ever one active cancellation target.
 */
class WorkManagerDownloadJobController(
    private val queue: QueueUseCases,
    private val scheduler: DownloadQueueScheduler,
    @Suppress("UNUSED_PARAMETER") private val repository: DownloadRepository,
) : DownloadJobController {
    override suspend fun enqueue(job: io.saaaveit.app.data.db.DownloadJobEntity): Long = queue.enqueue(job)

    override suspend fun cancel(jobId: Long) = queue.cancelActive()

    override fun startQueue() = scheduler.start()
}

@Module
@InstallIn(SingletonComponent::class)
object AppBindings {
    @Provides
    @Singleton
    fun provideDownloadJobController(
        queue: QueueUseCases,
        scheduler: DownloadQueueScheduler,
        repository: DownloadRepository,
    ): DownloadJobController = WorkManagerDownloadJobController(queue, scheduler, repository)
}
