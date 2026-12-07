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
    private val lingerMillis: Long = DEFAULT_LINGER_MILLIS,
) {
    private class Track(var first: Long, var last: Long, var flagged: Boolean) {
        val places = HashSet<Int>()
    }

    private val tracks = HashMap<String, Track>()

    /**
     * Records a sighting at [now]. Returns true once, when this address first meets the criteria.
     *
     * With [requireMovement] (the alert), a tracker must also have been heard in two places, because one that sits in
     * one spot is usually somebody's own. Somewhere not taught to the guard, or when places cannot be told apart, it
     * still counts after [lingerMillis], so a tracker is never silenced just because the phone cannot tell where it is.
     */
    fun onSighting(
        address: String,
        rssi: Int,
        now: Long,
        placeId: Int? = null,
        atSavedPlace: Boolean = false,
        requireMovement: Boolean = false,
    ): Boolean {
        val t = tracks[address]
        if (t == null || now - t.last > gapMillis) {
            tracks[address] = Track(now, now, false).also { placeId?.let { id -> it.places += id } }
            prune()
            return false
        }
        if (now <= t.last) return false
        t.last = now
        placeId?.let { t.places += it }
        val age = now - t.first
        val moved = !requireMovement || t.places.size >= 2 || (!atSavedPlace && age >= lingerMillis)
        if (!t.flagged && rssi >= minRssi && age >= minPresenceMillis && moved) {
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
        const val DEFAULT_LINGER_MILLIS = 30 * 60_000L
        const val DEFAULT_GAP_MILLIS = 3 * 60_000L
        const val DEFAULT_MIN_RSSI = -75
        const val ALERT_LABEL_ENTRY_ID = -1L

        /** True for tag-type devices the database knows. The generic Find-me service is too common to count. */
        fun isTracker(identity: DeviceIdentity): Boolean =
            identity.type == "Tracker tag" && identity.title?.startsWith("Find-me", ignoreCase = true) != true
    }
}
