package io.github.tonyispht.devicealert.core

/** Keeps the Scan nearby list from jumping around so a row can be tapped. */
object NearbyOrder {
    /** How often the visible list may change. */
    const val REFRESH_MILLIS = 1_500L

    /**
     * Rows already shown keep their position (with fresh values); devices seen for the first time are added at the
     * bottom, strongest signal first. Rows no longer in [latest] are dropped (for example after Rescan).
     */
    fun <T> merge(shown: List<T>, latest: List<T>, key: (T) -> String, strength: (T) -> Int): List<T> {
        val latestByKey = latest.associateBy(key)
        val kept = shown.mapNotNull { latestByKey[key(it)] }
        val keptKeys = kept.map(key).toSet()
        val added = latest.filter { key(it) !in keptKeys }.sortedByDescending(strength)
        return kept + added
    }

    /** 1 to 4 bars from the signal strength in dBm. */
    fun signalLevel(rssi: Int): Int = when {
        rssi >= -60 -> 4
        rssi >= -70 -> 3
        rssi >= -80 -> 2
        else -> 1
    }
}
