package io.github.tonyispht.devicealert.data

import io.github.tonyispht.devicealert.core.SeenHistory
import io.github.tonyispht.devicealert.core.SeenRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Devices seen by the Home scan, kept on the phone. Rotating random addresses without a name are not kept. */
class SeenDeviceRepository(private val dao: SeenDeviceDao) {
    val all: Flow<List<SeenRecord>> = dao.observeAll().map { rows -> rows.map { it.toRecord() } }

    suspend fun count(): Int = dao.count()

    /** One sighting of each device: (address, name, title, rssi). Returns the addresses that were new. */
    suspend fun record(sightings: List<Sighting>, now: Long): Set<String> {
        val keep = sightings.filter { SeenHistory.worthKeeping(it.address, it.name) }
        if (keep.isEmpty()) return emptySet()
        val old = dao.get(keep.map { it.address }).associateBy { it.address }
        val merged = keep.map { s ->
            SeenHistory.merge(old[s.address]?.toRecord(), s.address, s.name, s.title, s.rssi, now).toEntity()
        }
        dao.upsert(merged)
        dao.deleteOlderThan(now - SeenHistory.MAX_AGE_MILLIS)
        dao.trimToCount(SeenHistory.MAX_ROWS)
        return keep.map { it.address }.filter { it !in old }.toSet()
    }

    suspend fun clear() = dao.clear()

    class Sighting(val address: String, val name: String?, val title: String?, val rssi: Int)
}
