package io.saaaveit.app.data.repository

import io.saaaveit.app.data.db.HistoryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * In-memory library history with the same invariants as [RoomHistoryRepository]:
 * dedupe by URI, newest first by `whenEpoch`, at most 200 entries.
 */
class FakeHistoryRepository(
    initialEntries: List<HistoryEntity> = emptyList(),
) : HistoryRepository {
    private val lock = Mutex()
    private val _entries = MutableStateFlow<List<HistoryEntity>>(emptyList())

    init {
        _entries.value = normalise(initialEntries)
    }

    override fun observeAll(): Flow<List<HistoryEntity>> = _entries.asStateFlow()

    override suspend fun get(uri: String): HistoryEntity? = _entries.value.firstOrNull { it.uri == uri }

    override suspend fun record(entry: HistoryEntity) =
        lock.withLock {
            publish(listOf(entry))
        }

    override suspend fun recordAll(entries: List<HistoryEntity>) =
        lock.withLock {
            publish(entries)
        }

    override suspend fun remove(uri: String) =
        lock.withLock {
            _entries.value = _entries.value.filterNot { it.uri == uri }
        }

    override suspend fun clear() =
        lock.withLock {
            _entries.value = emptyList()
        }

    /** Immutable snapshot, newest first. */
    fun snapshot(): List<HistoryEntity> = _entries.value

    private fun publish(incoming: List<HistoryEntity>) {
        val byUri = LinkedHashMap<String, HistoryEntity>()
        _entries.value.forEach { byUri[it.uri] = it }
        incoming.forEach { byUri[it.uri] = it }
        _entries.value = normalise(byUri.values.toList())
    }

    private fun normalise(entries: List<HistoryEntity>): List<HistoryEntity> =
        entries
            .associateBy { it.uri }
            .values
            .sortedWith(compareByDescending<HistoryEntity> { it.whenEpoch }.thenBy { it.uri })
            .take(HistoryEntity.MAX_ENTRIES)
}
