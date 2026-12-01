package io.github.tonyispht.devicealert.core

import kotlin.math.abs
import kotlin.math.floor

/** How wide the Locate needle's signal window is. Far makes the needle react to weaker signals; Close-up needs a strong one. */
enum class LocateRange(val label: String, val weakest: Double, val strongest: Double) {
    FAR("Far", -105.0, -55.0),
    NORMAL("Normal", -100.0, -40.0),
    CLOSE("Close-up", -90.0, -30.0);

    fun strength(rssi: Double): Float = ((rssi - weakest) / (strongest - weakest)).toFloat().coerceIn(0f, 1f)
}

/**
 * Smooths signal readings and ignores one-off spikes. A reading more than [maxJump] dB from the median of the
 * recent readings is dropped, unless [acceptAfter] in a row say the same thing (then the signal really changed).
 */
class RssiSmoother(private val window: Int = 5, private val maxJump: Double = 14.0, private val acceptAfter: Int = 3) {
    private val recent = ArrayDeque<Int>()
    private var rejectedInARow = 0
    var value: Double? = null
        private set

    /** Adds a reading and returns the smoothed value. [alpha] is how much weight a new reading gets. */
    fun add(rssi: Int, alpha: Double = 0.35): Double {
        val median = median()
        val spike = median != null && recent.size >= 3 && abs(rssi - median) > maxJump
        if (spike && rejectedInARow < acceptAfter - 1) {
            rejectedInARow++
            return value ?: rssi.toDouble()
        }
        if (spike) recent.clear() // the signal really changed: start the median over
        rejectedInARow = 0
        recent.addLast(rssi)
        while (recent.size > window) recent.removeFirst()
        val previous = value
        val next = if (previous == null || spike) rssi.toDouble() else previous + alpha * (rssi - previous)
        value = next
        return next
    }

    fun reset(to: Int? = null) {
        recent.clear()
        rejectedInARow = 0
        value = to?.toDouble()
        if (to != null) recent.addLast(to)
    }

    private fun median(): Double? {
        if (recent.isEmpty()) return null
        val s = recent.sorted()
        return if (s.size % 2 == 1) s[s.size / 2].toDouble() else (s[s.size / 2 - 1] + s[s.size / 2]) / 2.0
    }
}

/** Finds the same Apple device again after it changed its random address. Best guess, never proof. */
object FollowDevice {
    data class Candidate(val address: String, val rssi: Int, val firstSeenMillis: Long, val title: String?)

    /**
     * [title] is what the database called the lost device; a candidate must have the same title, a random address,
     * have first appeared close to when the old address went quiet, and have a similar signal. Returns null when
     * nothing fits or two candidates are too close to tell apart.
     */
    fun pick(
        title: String?,
        lastRssi: Double,
        lostSinceMillis: Long,
        candidates: List<Candidate>,
        maxRssiGap: Double = 10.0,
        appearedWithinMillis: Long = 8_000L,
    ): Candidate? {
        if (title == null) return null
        val fits = candidates.filter {
            it.title == title &&
                AppleGrouping.isRandomAddress(it.address) &&
                it.firstSeenMillis >= lostSinceMillis - appearedWithinMillis &&
                abs(it.rssi - lastRssi) <= maxRssiGap
        }.sortedBy { abs(it.rssi - lastRssi) }
        val best = fits.firstOrNull() ?: return null
        val second = fits.getOrNull(1)
        if (second != null && abs(second.rssi - lastRssi) - abs(best.rssi - lastRssi) < 3.0) return null
        return best
    }
}

/** Remembers the strongest signal seen in each compass direction while the user turns around. */
class HeadingSectors(val count: Int = 12) {
    private val best = DoubleArray(count) { Double.NEGATIVE_INFINITY }

    fun sector(headingDegrees: Float): Int {
        val h = ((headingDegrees % 360f) + 360f) % 360f
        return floor(h / (360f / count)).toInt().coerceIn(0, count - 1)
    }

    fun record(headingDegrees: Float, rssi: Double) {
        val i = sector(headingDegrees)
        if (rssi > best[i]) best[i] = rssi
    }

    fun valueAt(i: Int): Double? = best[i].takeIf { it > Double.NEGATIVE_INFINITY }

    /** Centre of the strongest sector in degrees from north, or null before anything is recorded. */
    fun bestHeading(): Float? {
        var bi = -1
        for (i in 0 until count) if (best[i] > Double.NEGATIVE_INFINITY && (bi < 0 || best[i] > best[bi])) bi = i
        return if (bi < 0) null else (bi + 0.5f) * (360f / count)
    }

    fun reset() = best.fill(Double.NEGATIVE_INFINITY)
}
