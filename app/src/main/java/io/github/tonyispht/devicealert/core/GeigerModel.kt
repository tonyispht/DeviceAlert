package io.github.tonyispht.devicealert.core

import kotlin.math.ln

/** Maps signal strength to the click rate and heat level of the locate (Geiger counter) screen. */
object GeigerModel {
    const val WEAKEST_DBM = -100.0
    const val STRONGEST_DBM = -40.0
    const val LOST_AFTER_MILLIS = 4_000L

    /** 0 (very weak) to 1 (very strong). */
    fun strength(rssi: Double): Float = ((rssi - WEAKEST_DBM) / (STRONGEST_DBM - WEAKEST_DBM)).toFloat().coerceIn(0f, 1f)

    /** Smooths noisy readings. [alpha] is the weight of the new sample. */
    fun smooth(previous: Double?, sample: Int, alpha: Double = 0.35): Double =
        if (previous == null) sample.toDouble() else previous + alpha * (sample - previous)

    /** Average clicks per second: slow ticking when far, a buzz when close. */
    fun clicksPerSecond(strength: Float): Float = 0.8f + 24f * strength * strength

    /** Random gap before the next click, exponential like real radioactive decay. [u] is a random number in (0, 1]. */
    fun intervalMillis(clicksPerSecond: Float, u: Float): Long =
        (-ln(u.coerceIn(0.0001f, 1f).toDouble()) / clicksPerSecond * 1000.0).toLong().coerceIn(15L, 2_500L)

    /** 0 cold, 1 cool, 2 warm, 3 hot, 4 very close. */
    fun heat(strength: Float): Int = when {
        strength >= 0.85f -> 4
        strength >= 0.65f -> 3
        strength >= 0.45f -> 2
        strength >= 0.25f -> 1
        else -> 0
    }

    /** Positive when readings are getting stronger. Compares the latest [window] samples with the ones before. */
    fun trend(history: List<Float>, window: Int = 6): Float {
        if (history.size < window * 2) return 0f
        val recent = history.takeLast(window).average()
        val before = history.dropLast(window).takeLast(window).average()
        return (recent - before).toFloat()
    }
}
