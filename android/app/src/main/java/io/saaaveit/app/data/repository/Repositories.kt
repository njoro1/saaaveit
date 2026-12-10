package io.saaaveit.app.data.repository

import io.saaaveit.app.data.db.DownloadJobEntity
import io.saaaveit.app.data.db.HistoryEntity
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import io.saaaveit.app.domain.model.DefaultSubtitleMode
import kotlinx.coroutines.flow.Flow

/*
 * Repository interfaces only — workstream B supplies the concrete Room/DataStore
 * implementations and the fakes used by every other workstream during W0-W3:
 *   FakeDownloadRepository, FakeHistoryRepository, FakePreferencesRepository
 * on `agent/b`. E, F and D must test against those fakes, never against a real
 * database, an emulator or a device. No implementation belongs in this file.
 */

/** Queue access for the enqueue/retry/cancel use cases and the serialised worker. */
interface DownloadRepository {
    fun observeJobs(): Flow<List<DownloadJobEntity>>

    fun observeJob(id: Long): Flow<DownloadJobEntity?>

    suspend fun getJob(id: Long): DownloadJobEntity?

    /** Insert a new row with a fresh id; retry never mutates a terminal row. */
    suspend fun enqueue(job: DownloadJobEntity): Long

    suspend fun update(job: DownloadJobEntity)

    suspend fun delete(id: Long)

    /** Oldest queued job, for the one worker lane. */
    suspend fun nextQueued(): DownloadJobEntity?

    fun observePendingCount(): Flow<Int>

    /**
     * Duplicate guard from desktop `duplicate_key()`: identity is
     * `(video_id or url, format_selector, subtitle_lang)`, considered only for
     * pending/running rows. The caller must check this before enqueuing a retry.
     */
    suspend fun findActiveDuplicate(
        videoIdOrUrl: String,
        formatSelector: String,
        subtitleLang: String,
    ): DownloadJobEntity?
}

/** History of saved files (≤200 entries, deduped by URI, newest first). */
interface HistoryRepository {
    fun observeAll(): Flow<List<HistoryEntity>>

    suspend fun get(uri: String): HistoryEntity?

    /** Upsert by URI and enforce the 200-row cap. */
    suspend fun record(entry: HistoryEntity)

    suspend fun recordAll(entries: List<HistoryEntity>)

    suspend fun remove(uri: String)

    suspend fun clear()
}

/**
 * Settings persistence. Logical key names match desktop `store.settings()` and
 * plan §6.3; desktop-only window and `ui/shortcuts` keys are dropped.
 * Every setter is autosaved by the caller (desktop's 400 ms debounce).
 */
interface PreferencesRepository {
    val downloadTreeUri: Flow<String>
    val filenameTemplate: Flow<String>
    val defaultSubtitleMode: Flow<DefaultSubtitleMode>
    val theme: Flow<AppTheme>
    val accent: Flow<AccentName>
    val comfortable: Flow<Boolean>
    val reducedMotion: Flow<Boolean>

    /** Last format the user picked (codec wire value, "" = none remembered). */
    val lastFormatCodec: Flow<String>

    /** Last picked resolution height; 0 = Best/none remembered. */
    val lastFormatResolution: Flow<Int>

    /** Whether subtitle download UI/logic is enabled; off by default. */
    val subtitlesEnabled: Flow<Boolean>

    suspend fun setDownloadTreeUri(uri: String)

    suspend fun setFilenameTemplate(template: String)

    suspend fun setDefaultSubtitleMode(mode: DefaultSubtitleMode)

    suspend fun setTheme(theme: AppTheme)

    suspend fun setAccent(accent: AccentName)

    suspend fun setComfortable(enabled: Boolean)

    suspend fun setReducedMotion(enabled: Boolean)

    suspend fun setLastFormat(codec: String, resolution: Int)

    suspend fun setSubtitlesEnabled(enabled: Boolean)

    /** Danger zone: wipe all stored settings and reload defaults. */
    suspend fun clearAll()
}
