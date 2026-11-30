package io.github.tonyispht.devicealert.core

/**
 * Limits scan starts to [maxStarts] in any rolling [windowMillis]. Android silently rejects more than
 * 5 starts in 30 seconds, so the default allows 4. Every scan start must go through one instance.
 * A start recorded at time t stops counting at exactly t + [windowMillis]. Not thread-safe.
 */
class ScanRateLimiter(
    private val clock: Clock,
    private val maxStarts: Int = 4,
    private val windowMillis: Long = 30_000L,
) {
    private val starts = ArrayDeque<Long>()

    init {
        require(maxStarts > 0) { "maxStarts must be positive" }
        require(windowMillis > 0) { "windowMillis must be positive" }
    }

    /** Records a start and returns true if allowed; returns false (recording nothing) if over the limit. */
    fun tryAcquire(): Boolean {
        val now = clock.nowMillis()
        dropExpired(now)
        if (starts.size >= maxStarts) return false
        starts.addLast(now)
        return true
    }

    /** Milliseconds until a start would be allowed; 0 if one is allowed now. Records nothing. */
    fun millisUntilAllowed(): Long {
        val now = clock.nowMillis()
        dropExpired(now)
        if (starts.size < maxStarts) return 0L
        return starts.first() + windowMillis - now
    }

    private fun dropExpired(now: Long) {
        while (starts.isNotEmpty() && now - starts.first() >= windowMillis) starts.removeFirst()
    }
}
