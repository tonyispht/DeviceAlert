package io.github.tonyispht.devicealert.core

enum class AlertDecision { ALERT, SUPPRESS }

/**
 * Tracks when each device was last seen and last alerted, and decides whether a sighting should alert.
 *
 * Rules:
 * - The first sighting of a device alerts.
 * - A later sighting alerts only if the device was unseen for at least [goneMillis] before it (the gap
 *   since the previous sighting) AND at least the entry's cooldown has passed since the last alert.
 * - Repeated packets and scan restarts do not matter: only the gap between sightings counts, so this
 *   object must outlive scan restarts (it lives in the service, not the scanner).
 * - A device that returns before its cooldown has passed does not alert, and does not alert later
 *   while it stays present; it must leave and return again.
 *
 * Devices are keyed by normalized MAC address, so one device matching several entries alerts once.
 * Boundaries are inclusive: a gap of exactly [goneMillis] counts as gone, and a time of exactly the
 * cooldown since the last alert counts as elapsed.
 * Not thread-safe; call from one thread or synchronize externally.
 */
class PresenceTracker(
    private val clock: Clock,
    var goneMillis: Long = DEFAULT_GONE_MILLIS,
) {
    private class State(var lastSeen: Long, var lastAlert: Long)

    private val states = HashMap<String, State>()

    fun onSighting(address: String, cooldownMillis: Long): AlertDecision {
        val now = clock.nowMillis()
        val state = states[address]
        if (state == null) {
            states[address] = State(lastSeen = now, lastAlert = now)
            return AlertDecision.ALERT
        }
        val wasGone = now - state.lastSeen >= goneMillis
        val cooledDown = now - state.lastAlert >= cooldownMillis
        state.lastSeen = now
        return if (wasGone && cooledDown) {
            state.lastAlert = now
            AlertDecision.ALERT
        } else {
            AlertDecision.SUPPRESS
        }
    }

    /** Addresses seen within the gone period. */
    fun presentAddresses(): Set<String> {
        val now = clock.nowMillis()
        return states.filterValues { now - it.lastSeen < goneMillis }.keys.toSet()
    }

    /**
     * Forgets devices not seen for [maxAgeMillis]. Choose a value at least as long as the gone period
     * and the longest cooldown, or a pruned device will alert again as if new.
     */
    fun prune(maxAgeMillis: Long) {
        val now = clock.nowMillis()
        states.entries.removeAll { now - it.value.lastSeen >= maxAgeMillis }
    }

    fun clear() = states.clear()

    companion object {
        const val DEFAULT_GONE_MILLIS = 60_000L
    }
}
