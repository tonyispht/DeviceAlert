package io.github.tonyispht.devicealert.data

import io.github.tonyispht.devicealert.core.AppleGrouping
import io.github.tonyispht.devicealert.core.CollectionBackup
import io.github.tonyispht.devicealert.core.CollectionDay
import io.github.tonyispht.devicealert.core.CollectionDelta
import io.github.tonyispht.devicealert.core.CollectionGroups
import io.github.tonyispht.devicealert.core.CollectionMerge
import io.github.tonyispht.devicealert.core.CollectionRecord
import io.github.tonyispht.devicealert.core.CollectionReidentify
import io.github.tonyispht.devicealert.core.CollectionRetention
import io.github.tonyispht.devicealert.core.IdentityFields
import io.github.tonyispht.devicealert.core.SeenHistory
import io.github.tonyispht.devicealert.core.SeenRecord
import io.github.tonyispht.devicealert.core.devicedb.AddressKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.TimeZone

/**
 * The device collection, kept on the phone only. Nothing here is ever uploaded.
 * Writes arrive in batches from [io.github.tonyispht.devicealert.core.CollectionAggregator].
 */
class SeenDeviceRepository(
    private val dao: SeenDeviceDao,
    private val offsetMillis: (Long) -> Long = { TimeZone.getDefault().getOffset(it).toLong() },
) {
    val all: Flow<List<SeenRecord>> = dao.observeAll().map { rows -> rows.map { it.toRecord() } }

    /** The whole collection, most recently seen first. */
    val collection: Flow<List<CollectionRecord>> = dao.observeAll().map { rows -> rows.map { it.toCollection() } }

    /** One device of the collection, or null if it is not in it. */
    fun observe(address: String): Flow<CollectionRecord?> = dao.observeOne(address).map { it?.toCollection() }

    fun days(address: String): Flow<List<DeviceDayEntity>> = dao.observeDays(address)

    /** Most devices kept. Favorites are never removed. */
    @Volatile var cap: Int = CollectionRetention.DEFAULT_CAP

    /** Forget devices not seen for this long (favorites excepted). Null keeps them forever. */
    @Volatile var maxAgeMillis: Long? = null

    private var lastAgePruneMillis = 0L

    suspend fun count(): Int = dao.count()

    /** The number of devices in the collection, kept up to date. */
    val countFlow: Flow<Int> = dao.observeCount()

    /**
     * Writes a batch from the scanners. Returns the addresses of single devices that were not in the collection
     * before (group rows are not reported as new devices).
     */
    suspend fun applyDeltas(deltas: List<CollectionDelta>, nowMillis: Long): Set<String> {
        if (deltas.isEmpty()) return emptySet()
        val fresh = HashSet<String>()
        val dayOf = { t: Long -> CollectionMerge.dayNumber(t, offsetMillis(t)) }
        dao.applyBatch(deltas.map { it.address }) { old ->
            val rows = ArrayList<SeenDeviceEntity>(deltas.size)
            val days = ArrayList<DayBump>(deltas.size)
            for (d in deltas) {
                val before = old[d.address]
                if (before == null && !CollectionGroups.isGroup(d.address)) fresh += d.address
                rows += CollectionMerge.apply(before?.toCollection(), d, dayOf).toEntity()
                days += DayBump(d.address, dayOf(d.lastMillis), d.count, d.maxRssi)
            }
            rows to days
        }
        prune(nowMillis)
        return fresh
    }

    /** Deletes what the retention limits say, in the same way for every caller. */
    suspend fun prune(nowMillis: Long) {
        val limit = cap
        val age = maxAgeMillis
        val ageDue = age != null && nowMillis - lastAgePruneMillis >= AGE_PRUNE_EVERY_MILLIS
        if (dao.count() <= limit && !ageDue) return
        if (ageDue) lastAgePruneMillis = nowMillis
        val rows = dao.pruneRows().map { CollectionRetention.Row(it.address, it.favorite, it.lastSeenMillis) }
        val doomed = CollectionRetention.toPrune(rows, limit, age, nowMillis)
        doomed.chunked(400).forEach {
            dao.deleteRows(it)
            dao.deleteDaysFor(it)
        }
    }

    /** One sighting of each device from a caller that does not batch: (address, name, title, rssi). Returns new addresses. */
    suspend fun record(sightings: List<Sighting>, now: Long): Set<String> {
        val keep = sightings.filter { SeenHistory.worthKeeping(it.address, it.name) }
        if (keep.isEmpty()) return emptySet()
        val deltas = keep.map { s ->
            CollectionDelta(
                address = s.address, name = s.name, title = s.title, vendor = null, type = null, model = null,
                addressKind = if (AppleGrouping.isRandomAddress(s.address)) AddressKind.RANDOM.name else AddressKind.PUBLIC.name,
                clueMfr = null, clueServices = null,
                firstMillis = now, lastMillis = now, minRssi = s.rssi, maxRssi = s.rssi, count = 1, members = 0,
            )
        }
        return applyDeltas(deltas, now)
    }

    suspend fun setNotes(address: String, notes: String?) = dao.setNotes(address, notes?.trim()?.takeIf { it.isNotEmpty() })

    suspend fun setFavorite(address: String, favorite: Boolean) = dao.setFavorite(address, favorite)

    /** Keeps the name and model read from a device with its collection row, if the device is in the collection. */
    suspend fun setReadInfo(address: String, readName: String?, model: String?) = dao.setReadInfo(address, readName, model)

    /** Works the type, vendor and category out again for stored devices, for example after the rules were updated. Returns how many changed. */
    suspend fun reidentify(identify: (CollectionRecord) -> IdentityFields?): Int {
        val changed = CollectionReidentify.changed(dao.allRows().map { it.toCollection() }, identify)
        changed.chunked(400).forEach { dao.upsert(it.map { r -> r.toEntity() }) }
        return changed.size
    }

    /** Forget the whole collection: devices and their sighting history. Notes and favorites go too. */
    suspend fun clear() {
        dao.clear()
        dao.clearDays()
    }

    /** For backup and export: every device. */
    suspend fun snapshot(): List<CollectionRecord> = dao.allRows().map { it.toCollection() }

    /** For backup: every day of sightings. */
    suspend fun daysSnapshot(): List<CollectionDay> = dao.allDays().map { CollectionDay(it.address, it.day, it.sightings, it.maxRssi) }

    /** Forgets the names and model numbers read from devices, keeping everything else about them. */
    suspend fun clearReadInfo() = dao.clearReadInfo()

    /**
     * Adds devices and days from a backup (see [CollectionBackup.merge]). Returns how many devices were not in the
     * collection before. Counts are never added together, so restoring the same file twice changes nothing.
     */
    suspend fun restore(records: List<CollectionRecord>, days: List<CollectionDay>, nowMillis: Long): Int {
        if (records.isEmpty() && days.isEmpty()) return 0
        var added = 0
        dao.restore(
            records.map { it.address },
            { old ->
                records.map { r ->
                    val before = old[r.address]
                    if (before == null) added++
                    CollectionBackup.merge(before?.toCollection(), r).toEntity()
                }
            },
            days.map { DayBump(it.address, it.day, it.sightings, it.maxRssi) },
        )
        prune(nowMillis)
        return added
    }

    class Sighting(val address: String, val name: String?, val title: String?, val rssi: Int)

    private companion object {
        const val AGE_PRUNE_EVERY_MILLIS = 60 * 60_000L
    }
}
