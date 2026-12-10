package io.saaaveit.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Single Room database for the serialised queue and the capped library history.
 *
 * Entities, DAOs and column names are frozen in [DownloadJobEntity],
 * [HistoryEntity], [DownloadJobDao] and [HistoryDao]; this class only wires
 * them together. Observers are exposed as Flow by the DAOs, so callers get a
 * new list on every leg update without polling.
 */
@Database(
    entities = [DownloadJobEntity::class, HistoryEntity::class],
    version = SaaaveitDatabase.VERSION,
    exportSchema = true,
)
abstract class SaaaveitDatabase : RoomDatabase() {
    abstract fun downloadJobDao(): DownloadJobDao

    abstract fun historyDao(): HistoryDao

    companion object {
        const val NAME = "saaaveit.db"
        const val VERSION = 1
    }
}
