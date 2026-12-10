package io.saaaveit.app.work

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.saaaveit.app.util.AndroidThumbnailImageProcessor
import io.saaaveit.app.util.OkHttpThumbnailFetcher
import io.saaaveit.app.util.ThumbnailCache
import io.saaaveit.app.util.ThumbnailFetcher
import io.saaaveit.app.util.ThumbnailImageProcessor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Qualifier
import javax.inject.Singleton

/** IO dispatcher qualifier, so the worker and SAF copy can be tested with a fake. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

/** Injectable wall clock; tests use a fixed value for history timestamps. */
fun interface WorkClock {
    fun nowMillis(): Long
}

@Module
@InstallIn(SingletonComponent::class)
abstract class WorkBindingsModule {
    @Binds
    abstract fun safOperations(implementation: AndroidSafOperations): SafOperations

    @Binds
    abstract fun notificationBridge(implementation: AndroidNotificationBridge): NotificationBridge

    @Binds
    abstract fun notifier(implementation: DownloadNotifier): Notifier

    @Binds
    abstract fun queueScheduler(implementation: WorkManagerQueueScheduler): DownloadQueueScheduler

    @Binds
    abstract fun queueUseCases(implementation: DefaultQueueUseCases): QueueUseCases

    @Binds
    abstract fun thumbnailFetcher(implementation: OkHttpThumbnailFetcher): ThumbnailFetcher

    @Binds
    abstract fun thumbnailProcessor(implementation: AndroidThumbnailImageProcessor): ThumbnailImageProcessor
}

@Module
@InstallIn(SingletonComponent::class)
object WorkProvidersModule {
    @Provides
    @IoDispatcher
    fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Singleton
    fun workClock(): WorkClock = WorkClock { System.currentTimeMillis() }

    @Provides
    @Singleton
    fun thumbnailCache(
        @ApplicationContext context: Context,
        fetcher: ThumbnailFetcher,
        processor: ThumbnailImageProcessor,
        @IoDispatcher io: CoroutineDispatcher,
    ): ThumbnailCache = ThumbnailCache(context.filesDir, fetcher, processor, io)
}
