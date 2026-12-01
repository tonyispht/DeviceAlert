package io.github.tonyispht.devicealert.core

object BatteryInfo {
    /** Percent 0..100 from the battery broadcast's level and scale, or null when unreadable. */
    fun percent(level: Int, scale: Int): Int? =
        if (level < 0 || scale <= 0) null else (level * 100L / scale).toInt().coerceIn(0, 100)
}
