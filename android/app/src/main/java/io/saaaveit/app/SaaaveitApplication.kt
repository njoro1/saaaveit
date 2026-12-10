package io.saaaveit.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import io.saaaveit.app.util.AppLogger
import java.io.File
import javax.inject.Inject

/**
 * Application entry point. Provides the WorkManager configuration with the
 * Hilt worker factory — without this, WorkManager's default factory tries
 * to construct `DownloadQueueWorker` reflectively with `(Context,
 * WorkerParameters)` and every download fails instantly with
 * `NoSuchMethodException`. Also initializes the file-backed [AppLogger]
 * that Settings' View/Export log reads.
 */
@HiltAndroidApp
class SaaaveitApplication :
    Application(),
    Configuration.Provider {
        @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override fun onCreate() {
        super.onCreate()
        AppLogger.init(File(filesDir, "saaaveit.log"))
    }

    override val workManagerConfiguration: Configuration
        get() =
            Configuration
                .Builder()
                .setWorkerFactory(workerFactory)
                .build()
}
