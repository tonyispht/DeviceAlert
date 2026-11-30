package io.github.tonyispht.devicealert.data

import io.github.tonyispht.devicealert.core.WatchEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Stores the watch list. Callers validate entries first (see WatchEntryValidator). */
class WatchListRepository(private val dao: WatchEntryDao) {

    val entries: Flow<List<WatchEntry>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun get(id: Long): WatchEntry? = dao.get(id)?.toDomain()

    /** Inserts when [entry] has id 0, otherwise updates. Returns the entry's id. */
    suspend fun save(entry: WatchEntry): Long =
        if (entry.id == 0L) {
            dao.insert(entry.toEntity())
        } else {
            dao.update(entry.toEntity())
            entry.id
        }

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun setEnabled(id: Long, enabled: Boolean) = dao.setEnabled(id, enabled)
}
