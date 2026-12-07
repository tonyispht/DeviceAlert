package io.github.tonyispht.devicealert.core.guard

/** A place the user taught the guard: how to recognise it, and what is normally there. */
data class SavedPlace(
    val id: Int,
    val name: String,
    /** Wi-Fi access point addresses heard there. */
    val wifi: Set<String> = emptySet(),
    /** Fixed-address Bluetooth devices heard there. */
    val anchors: Set<String> = emptySet(),
    /** Devices that are normal there, so they are not newcomers. */
    val usual: Set<String> = emptySet(),
)

/** Where the phone appears to be. [saved] is true for a place the user taught. */
data class PlaceFix(val id: Int, val saved: Boolean, val name: String? = null)

/**
 * Tells places apart from what is around. Wi-Fi decides when both sides have it; otherwise fixed Bluetooth devices do.
 * Places that were not taught are remembered only until [forgetVisits]. Pure logic; times are passed in.
 */
class PlaceBook(saved: List<SavedPlace> = emptyList()) {
    private class Visit(val id: Int, var wifi: Set<String>, var anchors: Set<String>)

    private val savedPlaces = ArrayList(saved)
    private val visits = ArrayList<Visit>()
    private var nextVisit = FIRST_VISIT_ID
    private var lastSignalAt = 0L

    var current: PlaceFix? = null
        private set

    val saved: List<SavedPlace> get() = savedPlaces.toList()

    /** Number of different places that can be told apart right now. */
    val count: Int get() = savedPlaces.size + visits.size

    fun locate(nowMillis: Long, wifi: Set<String>, anchors: Set<String>): PlaceFix? {
        if (wifi.isEmpty() && anchors.size < MIN_SHARED_ANCHORS) {
            // Too little to go on. Keep the last answer for a while, then admit we do not know.
            if (nowMillis - lastSignalAt > STALE_MILLIS) current = null
            return current
        }
        lastSignalAt = nowMillis
        savedPlaces.firstOrNull { matches(wifi, anchors, it.wifi, it.anchors) }?.let {
            current = PlaceFix(it.id, true, it.name)
            return current
        }
        val visit = visits.firstOrNull { matches(wifi, anchors, it.wifi, it.anchors) }
        if (visit != null) {
            // Learn the other kind of signal too, so the place is still known when one of them goes quiet.
            if (visit.wifi.isEmpty()) visit.wifi = wifi
            if (visit.anchors.isEmpty()) visit.anchors = anchors
            current = PlaceFix(visit.id, false)
            return current
        }
        val here = visits.firstOrNull { it.id == current?.id }
        if (here != null && !comparable(wifi, anchors, here.wifi, here.anchors)) {
            // Nothing to compare with (for example Wi-Fi results went stale): assume we have not moved.
            if (here.wifi.isEmpty()) here.wifi = wifi
            if (here.anchors.isEmpty()) here.anchors = anchors
            return current
        }
        val added = Visit(nextVisit++, wifi, anchors)
        visits += added
        while (visits.size > MAX_VISITS) visits.removeAt(0)
        current = PlaceFix(added.id, false)
        return current
    }

    /** Saves a place, replacing the one with the same id. */
    fun put(place: SavedPlace) {
        val i = savedPlaces.indexOfFirst { it.id == place.id }
        if (i >= 0) savedPlaces[i] = place else savedPlaces += place
        current = PlaceFix(place.id, true, place.name)
    }

    fun remove(id: Int) {
        savedPlaces.removeAll { it.id == id }
        if (current?.id == id) current = null
    }

    fun replaceAll(places: List<SavedPlace>) {
        savedPlaces.clear()
        savedPlaces.addAll(places)
        forgetVisits()
    }

    fun forgetVisits() {
        visits.clear()
        current = null
        lastSignalAt = 0L
    }

    fun nextSavedId(): Int = (savedPlaces.maxOfOrNull { it.id } ?: 0) + 1

    companion object {
        const val MAX_VISITS = 50
        const val STALE_MILLIS = 5 * 60_000L
        const val MIN_SHARED_ANCHORS = 2
        private const val WIFI_OVERLAP = 0.4
        private const val ANCHOR_OVERLAP = 0.6
        private const val FIRST_VISIT_ID = 1000

        private fun comparable(wifi: Set<String>, anchors: Set<String>, pWifi: Set<String>, pAnchors: Set<String>): Boolean =
            (wifi.isNotEmpty() && pWifi.isNotEmpty()) || (anchors.size >= MIN_SHARED_ANCHORS && pAnchors.size >= MIN_SHARED_ANCHORS)

        /** Shared over the smaller set, so hearing only part of a place still matches it. */
        private fun overlap(a: Set<String>, b: Set<String>): Double =
            if (a.isEmpty() || b.isEmpty()) 0.0 else a.count { it in b }.toDouble() / minOf(a.size, b.size)

        fun matches(wifi: Set<String>, anchors: Set<String>, pWifi: Set<String>, pAnchors: Set<String>): Boolean =
            if (wifi.isNotEmpty() && pWifi.isNotEmpty()) overlap(wifi, pWifi) >= WIFI_OVERLAP
            else anchors.count { it in pAnchors } >= MIN_SHARED_ANCHORS && overlap(anchors, pAnchors) >= ANCHOR_OVERLAP
    }
}
