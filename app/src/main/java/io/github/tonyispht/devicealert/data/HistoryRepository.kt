package io.github.tonyispht.devicealert.data

import io.github.tonyispht.devicealert.core.Detection
import kotlinx.coroutines.flow.Flow

/** Detection history, capped by count and age. */
class HistoryRepository(private val dao: DetectionDao) {

    val entries: Flow<List<DetectionEntity>> = dao.observeAll()

    suspend fun get(id: Long): DetectionEntity? = dao.get(id)

    /** Stores a detection and trims old rows. Returns the new row id. */
    suspend fun add(detection: Detection, wallTimeMillis: Long): Long {
        val id = dao.insert(
            DetectionEntity(
                timeMillis = wallTimeMillis,
                entryId = detection.entry.id,
                label = detection.entry.label,
                address = detection.address,
                advertisedName = detection.advertisedName,
                rssi = detection.rssi,
                kind = detection.kind.name,
                why = detection.why.joinToString("\n") { it.replace('\n', ' ') },
                keys = detection.keys.joinToString("\n") { it.replace('\n', ' ') },
            ),
        )
        dao.trimToCount(MAX_ROWS)
        dao.deleteOlderThan(wallTimeMillis - MAX_AGE_MILLIS)
        return id
    }

    suspend fun clear() = dao.clear()

    companion object {
        const val MAX_ROWS = 500
        const val MAX_AGE_MILLIS = 30L * 24 * 60 * 60 * 1000
    }
}
