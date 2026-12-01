package io.github.tonyispht.devicealert.core

/** Chooses which device to connect to next, to read the name and model number it only gives out over a connection. Unnamed devices come first. */
object NameResolution {
    data class Candidate(
        val address: String,
        val rssi: Int,
        val lastSeenAgoMillis: Long,
        val connectable: Boolean,
        /** Named already (advertised, resolved or by the user). */
        val named: Boolean,
        /** Apple devices and trackers never give out a name, and connecting to them is pointless. */
        val skip: Boolean,
        /** A model number is already known. Named devices without one are still worth one connection. */
        val hasModel: Boolean = true,
    )

    data class Attempt(val count: Int, val lastMillis: Long)

    /** Returns the address to try next, or null. Strongest recently seen device first; failures are retried rarely. */
    fun pickNext(
        candidates: List<Candidate>,
        attempts: Map<String, Attempt>,
        now: Long,
        maxAttempts: Int = 2,
        retryAfterMillis: Long = 10 * 60_000L,
        minRssi: Int = -88,
        maxAgeMillis: Long = 5_000L,
    ): String? = candidates
        .filter { it.connectable && (!it.named || !it.hasModel) && !it.skip && it.rssi >= minRssi && it.lastSeenAgoMillis <= maxAgeMillis }
        .filter { c ->
            val a = attempts[c.address]
            a == null || (a.count < maxAttempts && now - a.lastMillis >= retryAfterMillis)
        }
        .sortedWith(compareBy<Candidate>({ it.named }, { -it.rssi }))
        .firstOrNull()
        ?.address

    /** Cleans up a name read from a device; null if nothing usable. */
    fun clean(raw: String?): String? =
        raw?.filter { !it.isISOControl() }?.trim()?.take(40)?.takeIf { it.isNotEmpty() }
}
