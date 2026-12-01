package io.github.tonyispht.devicealert.core

/** What the app remembers about a device it has seen. Times are wall-clock milliseconds. */
data class SeenRecord(
    val address: String,
    val name: String?,
    val title: String?,
    val firstSeenMillis: Long,
    val lastSeenMillis: Long,
    val minRssi: Int,
    val maxRssi: Int,
    /** Separate visits: a new one starts after the device was out of sight for [VISIT_GAP_MILLIS]. */
    val visits: Int,
)

object SeenHistory {
    const val VISIT_GAP_MILLIS = 5 * 60_000L
    const val MAX_ROWS = 3_000
    const val MAX_AGE_MILLIS = 60L * 24 * 60 * 60 * 1000

    /** Only devices worth remembering: a stable address, or one that advertises a name. Rotating random addresses are skipped. */
    fun worthKeeping(address: String, name: String?): Boolean =
        !AppleGrouping.isRandomAddress(address) || !name.isNullOrBlank()

    fun merge(old: SeenRecord?, address: String, name: String?, title: String?, rssi: Int, now: Long): SeenRecord =
        if (old == null) {
            SeenRecord(address, name, title, now, now, rssi, rssi, 1)
        } else {
            old.copy(
                name = name ?: old.name,
                title = title ?: old.title,
                lastSeenMillis = now,
                minRssi = minOf(old.minRssi, rssi),
                maxRssi = maxOf(old.maxRssi, rssi),
                visits = if (now - old.lastSeenMillis > VISIT_GAP_MILLIS) old.visits + 1 else old.visits,
            )
        }
}
