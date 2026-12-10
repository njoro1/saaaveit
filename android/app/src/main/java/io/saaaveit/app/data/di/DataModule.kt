package io.saaaveit.app.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.saaaveit.app.data.db.DownloadJobDao
import io.saaaveit.app.data.db.HistoryDao
import io.saaaveit.app.data.db.MIGRATIONS
import io.saaaveit.app.data.db.SaaaveitDatabase
import io.saaaveit.app.data.prefs.DataStorePreferencesRepository
import io.saaaveit.app.data.prefs.saaaveitPreferencesStore
import io.saaaveit.app.data.repository.DownloadRepository
import io.saaaveit.app.data.repository.HistoryRepository
import io.saaaveit.app.data.repository.PreferencesRepository
import io.saaaveit.app.data.repository.RoomDownloadRepository
import io.saaaveit.app.data.repository.RoomHistoryRepository
import io.saaaveit.app.data.staging.StagingFileStore
import io.saaaveit.app.data.staging.StagingRepository
import javax.inject.Singleton

/** Hilt wiring for the data layer. Screen/engine/worker modules stay with their owners. */
@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
    ): SaaaveitDatabase =
        Room.databaseBuilder(context, SaaaveitDatabase::class.java, SaaaveitDatabase.NAME)
            .addMigrations(*MIGRATIONS)
            .build()

    @Provides
    fun provideDownloadJobDao(database: SaaaveitDatabase): DownloadJobDao = database.downloadJobDao()

    @Provides
    fun provideHistoryDao(database: SaaaveitDatabase): HistoryDao = database.historyDao()

    @Provides
    @Singleton
    fun provideStagingRepository(
        @ApplicationContext context: Context,
    ): StagingRepository = StagingFileStore(context.filesDir)

    @Provides
    @Singleton
    fun providePreferencesDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = context.saaaveitPreferencesStore

    @Provides
    @Singleton
    fun providePreferencesRepository(impl: DataStorePreferencesRepository): PreferencesRepository = impl

    @Provides
    @Singleton
    fun provideDownloadRepository(impl: RoomDownloadRepository): DownloadRepository = impl

    @Provides
    @Singleton
    fun provideHistoryRepository(impl: RoomHistoryRepository): HistoryRepository = impl
}
