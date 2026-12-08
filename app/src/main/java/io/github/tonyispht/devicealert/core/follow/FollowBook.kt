package io.github.tonyispht.devicealert.core.follow

import io.github.tonyispht.devicealert.core.TrackPoint
import io.github.tonyispht.devicealert.core.TrackMap
import kotlin.math.hypot

/** Where the phone was when a device was heard. */
data class FollowPoint(val timeMillis: Long, val lat: Double, val lon: Double)

/** What is remembered about one device that has been near. Kept across restarts and days. */
data class FollowRecord(
    val key: String,
    val address: String,
    val label: String,
    val tracker: Boolean,
    val firstMillis: Long,
    val lastMillis: Long,
    /** Time it was heard without long breaks. */
    val togetherMillis: Long = 0,
    val days: Set<Long> = emptySet(),
    /** Names of Guard places it was heard at. */
    val places: Set<String> = emptySet(),
    val points: List<FollowPoint> = emptyList(),
)

enum class FollowLevel(val label: String) { LOW("Low"), POSSIBLE("Possibly following"), STRONG("Has been with you") }

data class FollowScore(val value: Int, val level: FollowLevel, val reasons: List<String>)

/** The "followed me" score: time together, distance moved together, separate areas and separate days. A guess, never proof. */
object FollowScoring {
    const val AREA_METERS = 400.0
    private const val METERS_PER_MILE = 1609.344
    private const val LEG_GAP_MILLIS = 30 * 60_000L
    private const val STILL_CAP = 25

    private fun meters(a: FollowPoint, b: FollowPoint): Double {
        val (e, n) = TrackMap.offset(TrackPoint(a.lat, a.lon, 0.0), TrackPoint(b.lat, b.lon, 0.0))
        return hypot(e, n)
    }

    /** Miles covered between positions that are close enough in time to be one trip. */
    fun miles(points: List<FollowPoint>): Double =
        points.zipWithNext().filter { (a, b) -> b.timeMillis - a.timeMillis <= LEG_GAP_MILLIS }.sumOf { (a, b) -> meters(a, b) } / METERS_PER_MILE

    fun areas(points: List<FollowPoint>): Int {
        val centers = ArrayList<FollowPoint>()
        for (p in points) if (centers.none { meters(it, p) <= AREA_METERS }) centers += p
        return centers.size
    }

    fun score(r: FollowRecord): FollowScore {
        val minutes = r.togetherMillis / 60_000
        val miles = miles(r.points)
        val areas = maxOf(areas(r.points), r.places.size)
        val days = r.days.size
        var value = minOf(30L, minutes / 2).toInt() +
            minOf(30.0, miles * 10).toInt() +
            minOf(25, maxOf(0, areas - 1) * 12) +
            minOf(15, maxOf(0, days - 1) * 8)
        // Something that never moved is usually a neighbor's, however long it was heard.
        if (areas < 2 && miles < 0.3) value = minOf(value, STILL_CAP)
        val level = when {
            value >= 60 -> FollowLevel.STRONG
            value >= 35 -> FollowLevel.POSSIBLE
            else -> FollowLevel.LOW
        }
        val reasons = buildList {
            add("Near you for $minutes min")
            if (miles >= 0.1) add("Moved about %,d ft with you".format(java.util.Locale.US, Math.round(miles * 52.8) * 100))
            if (areas >= 2) add("Heard in $areas separate areas")
            if (days >= 2) add("Heard on $days different days")
        }
        return FollowScore(value, level, reasons)
    }
}

/** Keeps the records. Pure logic with times passed in. */
class FollowBook(initial: List<FollowRecord> = emptyList()) {
    private val records = LinkedHashMap<String, FollowRecord>()

    init {
        initial.forEach { records[it.key] = it }
    }

    val all: List<FollowRecord> get() = records.values.toList()

    fun find(address: String): FollowRecord? = records.values.filter { it.address == address }.maxByOrNull { it.lastMillis }

    fun observe(
        key: String,
        address: String,
        label: String,
        tracker: Boolean,
        nowMillis: Long,
        day: Long,
        position: Pair<Double, Double>? = null,
        place: String? = null,
    ) {
        val old = records[key] ?: FollowRecord(key, address, label, tracker, nowMillis, nowMillis)
        val step = nowMillis - old.lastMillis
        var points = old.points
        if (position != null) {
            val next = FollowPoint(nowMillis, position.first, position.second)
            val last = points.lastOrNull()
            val moved = last == null || FollowScoring.miles(listOf(last.copy(timeMillis = nowMillis), next)) * 1609.344 >= MOVE_METERS
            if (moved) points = thin(points + next)
        }
        records[key] = old.copy(
            address = address,
            label = label,
            tracker = tracker || old.tracker,
            lastMillis = maxOf(old.lastMillis, nowMillis),
            togetherMillis = old.togetherMillis + if (step in 1..GAP_MILLIS) step else 0,
            days = old.days + day,
            places = if (place == null) old.places else old.places + place,
            points = points,
        )
    }

    /** Drops old records, brief ones after a day, and the weakest when there are too many. */
    fun prune(nowMillis: Long) {
        records.values.removeAll {
            val age = nowMillis - it.lastMillis
            age > KEEP_MILLIS || (age > DAY_MILLIS && it.togetherMillis < BRIEF_MILLIS && it.days.size < 2)
        }
        if (records.size > MAX_RECORDS) {
            records.values.sortedWith(compareBy({ it.togetherMillis }, { it.lastMillis }))
                .take(records.size - MAX_RECORDS).map { it.key }.forEach { records.remove(it) }
        }
    }

    fun remove(key: String) {
        records.remove(key)
    }

    fun removeAddress(address: String) {
        records.values.removeAll { it.address.equals(address, ignoreCase = true) }
    }

    /** Forgets positions, for one device or for all. */
    fun forgetPositions(address: String? = null) {
        for ((key, r) in records.entries.toList()) {
            if (address == null || r.address.equals(address, ignoreCase = true)) records[key] = r.copy(points = emptyList())
        }
    }

    fun clear() = records.clear()

    private fun thin(points: List<FollowPoint>): List<FollowPoint> =
        if (points.size <= MAX_POINTS) points else points.filterIndexed { i, _ -> i % 2 == 0 || i == points.lastIndex }

    companion object {
        const val GAP_MILLIS = 5 * 60_000L
        const val MOVE_METERS = 100.0
        const val MAX_POINTS = 120
        const val MAX_RECORDS = 800
        private const val DAY_MILLIS = 86_400_000L
        private const val KEEP_MILLIS = 14 * DAY_MILLIS
        private const val BRIEF_MILLIS = 5 * 60_000L
    }
}

/** One line per record, tab separated. Unreadable lines are skipped. */
object FollowCodec {
    private fun clean(text: String) = text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
    private fun item(text: String) = clean(text).replace('|', ' ')

    fun encode(records: List<FollowRecord>): String = records.joinToString("\n") { r ->
        listOf(
            clean(r.key), clean(r.address), clean(r.label), if (r.tracker) "1" else "0",
            r.firstMillis, r.lastMillis, r.togetherMillis,
            r.days.joinToString("|"),
            r.places.joinToString("|") { item(it) },
            r.points.joinToString("|") { "${it.timeMillis},${it.lat},${it.lon}" },
        ).joinToString("\t")
    }

    fun decode(text: String): List<FollowRecord> = text.split('\n').mapNotNull { line ->
        val p = line.split('\t')
        if (p.size != 10) return@mapNotNull null
        FollowRecord(
            key = p[0].ifEmpty { return@mapNotNull null },
            address = p[1],
            label = p[2],
            tracker = p[3] == "1",
            firstMillis = p[4].toLongOrNull() ?: return@mapNotNull null,
            lastMillis = p[5].toLongOrNull() ?: return@mapNotNull null,
            togetherMillis = p[6].toLongOrNull() ?: return@mapNotNull null,
            days = p[7].split('|').mapNotNullTo(LinkedHashSet()) { it.toLongOrNull() },
            places = p[8].split('|').filterTo(LinkedHashSet()) { it.isNotEmpty() },
            points = p[9].split('|').mapNotNull { s ->
                val f = s.split(',')
                if (f.size != 3) null
                else FollowPoint(f[0].toLongOrNull() ?: return@mapNotNull null, f[1].toDoubleOrNull() ?: return@mapNotNull null, f[2].toDoubleOrNull() ?: return@mapNotNull null)
            },
        )
    }
}
