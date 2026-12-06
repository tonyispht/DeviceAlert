package io.github.tonyispht.devicealert.core.signal

import kotlin.math.abs

/**
 * How fast each device's signal is rising or falling: -3 (receding fast) to +3 (approaching fast), 0 steady.
 * Levels use a little hysteresis so the arrows do not flicker. Same thresholds as Specter, in dB per second.
 */
class TrendBook(private val maxEntries: Int = 800) {
    private class Entry(var smooth: Double, var timeMillis: Long) {
        var slope = 0.0
        var level = 0
    }

    private val entries = HashMap<String, Entry>()

    /** Call with the latest smoothed signal. Returns the level. Updates at most four times a second per device. */
    @Synchronized
    fun update(address: String, smoothRssi: Double, nowMillis: Long, live: Boolean): Int {
        val e = entries[address]
        if (e == null) {
            if (entries.size >= maxEntries) entries.entries.sortedBy { it.value.timeMillis }.take(100).forEach { entries.remove(it.key) }
            entries[address] = Entry(smoothRssi, nowMillis)
            return 0
        }
        val dtMillis = nowMillis - e.timeMillis
        if (dtMillis < STEP_MILLIS) return e.level
        val dt = maxOf(0.05, dtMillis / 1000.0)
        val instant = if (live) (smoothRssi - e.smooth) / dt else 0.0
        e.smooth = smoothRssi
        e.timeMillis = nowMillis
        e.slope += (instant - e.slope) * (if (live) 0.10 else 0.5)
        val magnitude = abs(e.slope)
        val current = abs(e.level)
        var newLevel = 0
        for (k in 3 downTo 1) {
            val threshold = (if (k == current) OUT else IN)[k - 1]
            if (magnitude >= threshold) {
                newLevel = k
                break
            }
        }
        e.level = if (!live) 0 else if (e.slope > 0) newLevel else -newLevel
        return e.level
    }

    @Synchronized
    fun level(address: String): Int = entries[address]?.level ?: 0

    @Synchronized
    fun clear() = entries.clear()

    companion object {
        const val STEP_MILLIS = 250L
        private val IN = doubleArrayOf(0.5, 1.1, 2.2)
        private val OUT = doubleArrayOf(0.3, 0.8, 1.7)

        /** "»»" approaching, "««" receding, "·" steady. */
        fun arrows(level: Int): String = when {
            level == 0 -> "·"
            level > 0 -> "»".repeat(level)
            else -> "«".repeat(-level)
        }

        fun words(level: Int): String = when {
            level == 0 -> "steady"
            level > 0 -> "approaching" + if (level >= 3) " fast" else ""
            else -> "receding" + if (level <= -3) " fast" else ""
        }
    }
}
