package io.github.tonyispht.devicealert.core

enum class NearbySortMode { SIGNAL, NEWEST, NAME }

/** Ordering and signal helpers for the Scan nearby list. */
object NearbyOrder {
    /** How often the visible list may change, so rows hold still long enough to tap. */
    const val REFRESH_MILLIS = 1_500L

    /** Strongest signal first, newest discovery first, or alphabetical (unnamed last). */
    fun <T> sort(
        items: List<T>,
        mode: NearbySortMode,
        rssi: (T) -> Int,
        firstSeen: (T) -> Long,
        name: (T) -> String?,
        key: (T) -> String,
    ): List<T> = when (mode) {
        NearbySortMode.SIGNAL -> items.sortedWith(compareByDescending<T> { rssi(it) }.thenBy { key(it) })
        NearbySortMode.NEWEST -> items.sortedWith(compareByDescending<T> { firstSeen(it) }.thenBy { key(it) })
        NearbySortMode.NAME -> items.sortedWith(
            compareBy<T> { name(it).isNullOrBlank() }.thenBy { name(it)?.lowercase().orEmpty() }.thenBy { key(it) },
        )
    }

    /** 1 to 4 bars from the signal strength in dBm. */
    fun signalLevel(rssi: Int): Int = when {
        rssi >= -60 -> 4
        rssi >= -70 -> 3
        rssi >= -80 -> 2
        else -> 1
    }
}
