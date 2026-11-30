package io.github.tonyispht.devicealert.core

/** Exponential backoff: base, 2x base, 4x base ... capped at [maxMillis]. */
class Backoff(
    private val baseMillis: Long = 2_000L,
    private val maxMillis: Long = 60_000L,
) {
    var failures: Int = 0
        private set

    /** Records a failure and returns how long to wait before the next attempt. */
    fun nextDelayMillis(): Long {
        failures++
        val exponent = (failures - 1).coerceAtMost(20)
        return (baseMillis shl exponent).coerceAtMost(maxMillis)
    }

    fun reset() {
        failures = 0
    }
}
