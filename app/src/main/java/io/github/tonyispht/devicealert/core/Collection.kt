package io.github.tonyispht.devicealert.core

import io.github.tonyispht.devicealert.core.devicedb.AddressKind

/**
 * One device in the permanent collection. Times are wall-clock milliseconds. A "group" row (address starts with
 * [CollectionGroups.PREFIX]) stands for many devices that rotate their address, such as phones or Apple devices.
 */
data class CollectionRecord(
    val address: String,
    /** Name the device advertises. */
    val name: String?,
    /** Name read from the device over a connection. */
    val readName: String?,
    val model: String?,
    /** Short label for lists (model, else type, else vendor). */
    val title: String?,
    val vendor: String?,
    val type: String?,
    /** [DeviceCategory] name, or null when the type is not known. */
    val category: String?,
    val addressKind: String,
    val firstSeenMillis: Long,
    val lastSeenMillis: Long,
    val minRssi: Int,
    val maxRssi: Int,
    /** Separate visits: a new one starts after the device was out of sight for [SeenHistory.VISIT_GAP_MILLIS]. */
    val visits: Int,
    val daysSeen: Int,
    val sightings: Int,
    /** For a group row: the most different addresses seen at the same time. 0 for a single device. */
    val peakAtOnce: Int,
    /** What the advertisement showed, kept so the type can be worked out again when the rules improve. */
    val clueMfr: String?,
    val clueServices: String?,
    val notes: String?,
    val favorite: Boolean,
) {
    val isGroup: Boolean get() = CollectionGroups.isGroup(address)
}

/** The identification fields that can change when the device rules improve. */
data class IdentityFields(val vendor: String?, val type: String?, val model: String?, val title: String?)

/** One advertisement seen by a scanner, already identified. */
class CollectionSighting(
    val address: String,
    val name: String?,
    val rssi: Int,
    val title: String?,
    val vendor: String?,
    val type: String?,
    val model: String?,
    val addressKind: AddressKind,
    val clueMfr: String?,
    val clueServices: String?,
)

/** Everything one scan session learned about one device (or group) since the last flush. */
class CollectionDelta(
    val address: String,
    val name: String?,
    val title: String?,
    val vendor: String?,
    val type: String?,
    val model: String?,
    val addressKind: String,
    val clueMfr: String?,
    val clueServices: String?,
    val firstMillis: Long,
    val lastMillis: Long,
    val minRssi: Int,
    val maxRssi: Int,
    val count: Int,
    /** Groups only: different addresses seen in this batch. */
    val members: Int,
)

object CollectionGroups {
    const val PREFIX = "group:"

    fun isGroup(address: String) = address.startsWith(PREFIX)

    /** One group per kind of device, for example "group:apple device". Null when the device is not recognised at all. */
    fun keyFor(type: String?, vendor: String?): String? {
        val t = type?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val v = vendor?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val base = t ?: v ?: return null
        return PREFIX + base.replace(Regex("\\s+"), " ").take(48)
    }

    /** Readable title of a group row. */
    fun label(type: String?, vendor: String?): String = (type?.takeIf { it.isNotBlank() } ?: vendor ?: "Device") + " (rotating address)"
}

/**
 * Collects sightings in memory so the scanners never touch the database per advertisement. The owner flushes it
 * on a timer with [drain]. Rotating random addresses are handled so one phone cannot fill the collection:
 * - a random address with a name is kept only after it has been seen for [confirmSpanMillis] (and more than once);
 * - a random address without a name is never kept alone; recognised ones count toward one group row per kind;
 * - an unrecognised random address without a name is dropped.
 * Addresses that do not rotate are kept at once, recognised or not.
 */
class CollectionAggregator(
    private val confirmSpanMillis: Long = 60_000L,
    private val pendingExpireMillis: Long = 10 * 60_000L,
    private val maxPending: Int = 2_000,
    private val maxDirty: Int = 6_000,
) {
    private class Acc(var s: CollectionSighting, var key: String, var first: Long, var last: Long) {
        var count = 0
        var minRssi = s.rssi
        var maxRssi = s.rssi
        val members = HashSet<String>()
        fun add(sighting: CollectionSighting, now: Long) {
            val prev = s
            s = CollectionSighting(
                sighting.address,
                sighting.name ?: prev.name,
                sighting.rssi,
                sighting.title ?: prev.title,
                sighting.vendor ?: prev.vendor,
                sighting.type ?: prev.type,
                sighting.model ?: prev.model,
                sighting.addressKind,
                sighting.clueMfr ?: prev.clueMfr,
                sighting.clueServices ?: prev.clueServices,
            )
            count++
            last = now
            if (sighting.rssi < minRssi) minRssi = sighting.rssi
            if (sighting.rssi > maxRssi) maxRssi = sighting.rssi
        }
    }

    private val dirty = LinkedHashMap<String, Acc>()
    private val groups = LinkedHashMap<String, Acc>()
    private val pending = LinkedHashMap<String, Acc>()
    private val confirmed = LinkedHashSet<String>()
    private var lastFlushMillis = Long.MIN_VALUE

    /** Throws away everything collected but not yet written, for example after "Forget collection". */
    @Synchronized
    fun clear() {
        dirty.clear(); groups.clear(); pending.clear(); confirmed.clear()
    }

    /** How many sightings of random addresses were dropped or held back. For diagnostics and tests. */
    @get:Synchronized var held = 0L
        private set

    /** Records one advertisement. [nowMillis] is wall-clock time. Cheap: hash lookups only. */
    @Synchronized
    fun onSighting(s: CollectionSighting, nowMillis: Long) {
        val random = s.addressKind == AddressKind.RANDOM
        if (!random) {
            addTo(dirty, s.address, s, nowMillis)
            trimDirty()
            return
        }
        if (s.name.isNullOrBlank()) {
            val key = CollectionGroups.keyFor(s.type, s.vendor)
            if (key == null) {
                held++
                return
            }
            val acc = groups.getOrPut(key) { Acc(s, key, nowMillis, nowMillis) }
            acc.add(s, nowMillis)
            acc.members += s.address
            return
        }
        if (s.address in confirmed) {
            addTo(dirty, s.address, s, nowMillis)
            trimDirty()
            return
        }
        val acc = pending.getOrPut(s.address) { Acc(s, s.address, nowMillis, nowMillis) }
        acc.add(s, nowMillis)
        if (acc.count >= 2 && acc.last - acc.first >= confirmSpanMillis) {
            pending.remove(s.address)
            confirmed += s.address
            if (confirmed.size > MAX_CONFIRMED) confirmed.remove(confirmed.first())
            dirty[s.address] = acc
            trimDirty()
        } else {
            held++
        }
    }

    private fun addTo(map: LinkedHashMap<String, Acc>, key: String, s: CollectionSighting, now: Long) {
        map.getOrPut(key) { Acc(s, key, now, now) }.add(s, now)
    }

    private fun trimDirty() {
        while (dirty.size > maxDirty) dirty.remove(dirty.keys.first())
    }

    /** Whether anything is waiting and [intervalMillis] has passed since the last [drain]. */
    @Synchronized
    fun shouldFlush(nowMillis: Long, intervalMillis: Long): Boolean =
        (dirty.isNotEmpty() || groups.isNotEmpty()) && (lastFlushMillis == Long.MIN_VALUE || nowMillis - lastFlushMillis >= intervalMillis)

    @Synchronized
    fun hasWork(): Boolean = dirty.isNotEmpty() || groups.isNotEmpty()

    /** Takes everything collected so far and starts again. Also forgets random addresses that were never confirmed. */
    @Synchronized
    fun drain(nowMillis: Long): List<CollectionDelta> {
        lastFlushMillis = nowMillis
        val out = ArrayList<CollectionDelta>(dirty.size + groups.size)
        for (a in dirty.values) out += toDelta(a, a.s.address, 0)
        for ((key, a) in groups) out += toDelta(a, key, a.members.size)
        dirty.clear()
        groups.clear()
        val it = pending.entries.iterator()
        while (it.hasNext()) if (nowMillis - it.next().value.last > pendingExpireMillis) it.remove()
        while (pending.size > maxPending) pending.remove(pending.keys.first())
        return out
    }

    private fun toDelta(a: Acc, address: String, members: Int): CollectionDelta {
        val group = CollectionGroups.isGroup(address)
        val name = if (group) null else a.s.name
        return CollectionDelta(
            address = address,
            name = name,
            title = if (group) CollectionGroups.label(a.s.type, a.s.vendor) else a.s.title,
            vendor = a.s.vendor,
            type = a.s.type,
            model = if (group) null else a.s.model,
            addressKind = if (group) AddressKind.RANDOM.name else a.s.addressKind.name,
            clueMfr = a.s.clueMfr,
            clueServices = a.s.clueServices,
            firstMillis = a.first,
            lastMillis = a.last,
            minRssi = a.minRssi,
            maxRssi = a.maxRssi,
            count = a.count,
            members = members,
        )
    }

    companion object {
        private const val MAX_CONFIRMED = 4_000
    }
}

object CollectionMerge {
    /**
     * Folds what one session saw into the stored record. Your own notes and favorite flag are never touched.
     * [dayOf] maps a time to a local calendar day number so days seen can be counted.
     */
    fun apply(old: CollectionRecord?, d: CollectionDelta, dayOf: (Long) -> Long): CollectionRecord {
        val category = DeviceCategory.of(d.type)?.name
        if (old == null) {
            return CollectionRecord(
                address = d.address,
                name = d.name,
                readName = null,
                model = d.model,
                title = d.title,
                vendor = d.vendor,
                type = d.type,
                category = category,
                addressKind = d.addressKind,
                firstSeenMillis = d.firstMillis,
                lastSeenMillis = d.lastMillis,
                minRssi = d.minRssi,
                maxRssi = d.maxRssi,
                visits = 1,
                daysSeen = if (dayOf(d.firstMillis) == dayOf(d.lastMillis)) 1 else 2,
                sightings = d.count,
                peakAtOnce = d.members,
                clueMfr = d.clueMfr,
                clueServices = d.clueServices,
                notes = null,
                favorite = false,
            )
        }
        val newDay = dayOf(d.lastMillis) > dayOf(old.lastSeenMillis)
        val newVisit = d.firstMillis - old.lastSeenMillis > SeenHistory.VISIT_GAP_MILLIS
        return old.copy(
            name = d.name ?: old.name,
            model = d.model ?: old.model,
            title = d.title ?: old.title,
            vendor = d.vendor ?: old.vendor,
            type = d.type ?: old.type,
            category = category ?: old.category,
            firstSeenMillis = minOf(old.firstSeenMillis, d.firstMillis),
            lastSeenMillis = maxOf(old.lastSeenMillis, d.lastMillis),
            minRssi = minOf(old.minRssi, d.minRssi),
            maxRssi = maxOf(old.maxRssi, d.maxRssi),
            visits = old.visits + if (newVisit) 1 else 0,
            daysSeen = old.daysSeen + if (newDay) 1 else 0,
            sightings = (old.sightings.toLong() + d.count).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            peakAtOnce = maxOf(old.peakAtOnce, d.members),
            clueMfr = d.clueMfr ?: old.clueMfr,
            clueServices = d.clueServices ?: old.clueServices,
        )
    }

    /** Local calendar day number (days since 1970 in the given zone offset). */
    fun dayNumber(millis: Long, offsetMillis: Long): Long = Math.floorDiv(millis + offsetMillis, 86_400_000L)
}

/** What to delete to keep the collection within its limits. Favorites are never deleted. */
object CollectionRetention {
    const val DEFAULT_CAP = 20_000
    val CAPS = listOf(5_000, 20_000, 50_000)

    /** Choices for "forget devices not seen for": 0 keeps them forever. */
    val AGE_DAYS = listOf(0, 365, 180, 90)

    class Row(val address: String, val favorite: Boolean, val lastSeenMillis: Long)

    /**
     * Addresses to delete. Non-favorites older than [maxAgeMillis] (when set) go first; then the least recently
     * seen non-favorites go until at most [cap] rows remain. If the favorites alone exceed [cap], nothing more is deleted.
     */
    fun toPrune(rows: List<Row>, cap: Int, maxAgeMillis: Long?, nowMillis: Long): List<String> {
        val out = LinkedHashSet<String>()
        if (maxAgeMillis != null) rows.filter { !it.favorite && nowMillis - it.lastSeenMillis > maxAgeMillis }.forEach { out += it.address }
        val left = rows.filter { it.address !in out }
        val room = (cap - left.count { it.favorite }).coerceAtLeast(0)
        val keepers = left.filter { !it.favorite }.sortedByDescending { it.lastSeenMillis }
        keepers.drop(room).forEach { out += it.address }
        return out.toList()
    }
}

/** Compact text form of the advertisement clues, so a device can be identified again later. */
object CollectionClues {
    private const val MAX_MFR = 3
    private const val MAX_SERVICES = 8

    fun encodeMfr(manufacturerHex: Map<Int, String>): String? =
        manufacturerHex.entries.sortedBy { it.key }.take(MAX_MFR)
            .joinToString(";") { "%04x:%s".format(it.key, it.value.lowercase()) }
            .takeIf { it.isNotEmpty() }

    fun decodeMfr(text: String?): Map<Int, String> {
        if (text.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<Int, String>()
        for (part in text.split(';')) {
            val i = part.indexOf(':')
            if (i <= 0) continue
            val id = part.substring(0, i).toIntOrNull(16) ?: continue
            val hex = part.substring(i + 1)
            if (hex.all { it in '0'..'9' || it in 'a'..'f' }) out[id] = hex
        }
        return out
    }

    fun encodeServices(uuids: List<String>): String? =
        uuids.map { it.lowercase().trim() }.filter { it.isNotEmpty() && ',' !in it }.distinct().take(MAX_SERVICES)
            .joinToString(",").takeIf { it.isNotEmpty() }

    fun decodeServices(text: String?): List<String> =
        text?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
}

/** Applies better identification to stored records after the device rules change. */
object CollectionReidentify {
    /**
     * Returns only the records whose type, vendor, model or title changed. Group rows and rows without clues,
     * name or model are left alone. Your own notes, favorite flag and times are untouched.
     */
    fun changed(records: List<CollectionRecord>, identify: (CollectionRecord) -> IdentityFields?): List<CollectionRecord> {
        val out = ArrayList<CollectionRecord>()
        for (r in records) {
            if (r.isGroup) continue
            val id = identify(r) ?: continue
            val type = id.type ?: r.type
            val next = r.copy(
                vendor = id.vendor ?: r.vendor,
                type = type,
                model = id.model ?: r.model,
                title = id.title ?: r.title,
                category = DeviceCategory.of(type)?.name ?: r.category,
            )
            if (next != r) out += next
        }
        return out
    }
}
