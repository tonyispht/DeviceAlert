package io.github.tonyispht.devicealert.core

import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentity

/**
 * Flags a tracker-type signal that stays near for a long time, which is how an unknown tracker travelling with
 * you looks. Addresses rotate, so this only follows one address while it lasts. It is a heuristic: a nearby
 * phone that sends Find My packets can look the same, and a tracker whose address changes often can be missed.
 */
class TrackerWatch(
    private val minPresenceMillis: Long = DEFAULT_MIN_PRESENCE_MILLIS,
    private val gapMillis: Long = DEFAULT_GAP_MILLIS,
    private val minRssi: Int = DEFAULT_MIN_RSSI,
    private val maxTracked: Int = 400,
) {
    private class Track(var first: Long, var last: Long, var flagged: Boolean)

    private val tracks = HashMap<String, Track>()

    /** Records a sighting at [now]. Returns true once, when this address first meets the criteria. */
    fun onSighting(address: String, rssi: Int, now: Long): Boolean {
        val t = tracks[address]
        if (t == null || now - t.last > gapMillis) {
            tracks[address] = Track(now, now, false)
            prune()
            return false
        }
        if (now <= t.last) return false
        t.last = now
        if (!t.flagged && rssi >= minRssi && now - t.first >= minPresenceMillis) {
            t.flagged = true
            return true
        }
        return false
    }

    fun isFlagged(address: String, now: Long): Boolean =
        tracks[address]?.let { it.flagged && now - it.last <= gapMillis } == true

    /** Forgets everything, for example after a restart of scanning. */
    fun clear() = tracks.clear()

    private fun prune() {
        if (tracks.size <= maxTracked) return
        val drop = tracks.entries.sortedBy { it.value.last }.take(tracks.size - maxTracked).map { it.key }
        drop.forEach { tracks.remove(it) }
    }

    companion object {
        const val DEFAULT_MIN_PRESENCE_MILLIS = 10 * 60_000L
        const val DEFAULT_GAP_MILLIS = 3 * 60_000L
        const val DEFAULT_MIN_RSSI = -75
        const val ALERT_LABEL_ENTRY_ID = -1L

        /** True for tag-type devices the database knows. The generic Find-me service is too common to count. */
        fun isTracker(identity: DeviceIdentity): Boolean =
            identity.type == "Tracker tag" && identity.title?.startsWith("Find-me", ignoreCase = true) != true
    }
}
