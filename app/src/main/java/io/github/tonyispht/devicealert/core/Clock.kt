package io.github.tonyispht.devicealert.core

/** Source of monotonic time in milliseconds. Injected so time-based logic can be tested. */
fun interface Clock {
    fun nowMillis(): Long
}

/** Monotonic clock backed by [System.nanoTime]. Not wall-clock time; it only measures elapsed time. */
object MonotonicClock : Clock {
    override fun nowMillis(): Long = System.nanoTime() / 1_000_000L
}
