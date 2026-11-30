package io.github.tonyispht.devicealert.core

/** A new detection that should alert. [address] is normalized. */
data class Detection(
    val entry: WatchEntry,
    val address: String,
    val advertisedName: String?,
    val rssi: Int,
)

/** A matched device that is currently in range, for display. */
data class SeenDevice(
    val label: String,
    val address: String,
    val advertisedName: String?,
    val rssi: Int,
    val lastSeenMillis: Long,
)

/**
 * Turns raw observations into detections. Matches again in code (after any hardware filter), resolves a
 * device matching several entries to one primary entry, and asks the [PresenceTracker] whether to alert.
 * Must outlive scan restarts. Not thread-safe.
 */
class DetectionProcessor(
    private val tracker: PresenceTracker,
    private val clock: Clock,
) {
    private class Seen(var observation: Observation, var entry: WatchEntry, var lastSeen: Long)

    private val seen = HashMap<String, Seen>()

    var entries: List<WatchEntry> = emptyList()
        private set

    fun setEntries(newEntries: List<WatchEntry>) {
        entries = newEntries
        // Drop devices that no longer match anything on the list.
        seen.entries.removeAll { DeviceMatcher.primaryMatch(entries, it.value.observation) == null }
    }

    /** Returns a [Detection] when this sighting should alert, otherwise null. */
    fun process(observation: Observation): Detection? {
        val entry = DeviceMatcher.primaryMatch(entries, observation) ?: return null
        val address = MacAddress.normalize(observation.address) ?: observation.address.uppercase()
        val now = clock.nowMillis()
        val previous = seen[address]
        if (previous == null) seen[address] = Seen(observation, entry, now)
        else {
            previous.observation = observation
            previous.entry = entry
            previous.lastSeen = now
        }
        val decision = tracker.onSighting(address, entry.cooldownSeconds * 1000L)
        if (decision != AlertDecision.ALERT) return null
        return Detection(
            entry = entry,
            address = address,
            advertisedName = observation.scanRecordName ?: observation.cachedName,
            rssi = observation.rssi,
        )
    }

    /** Matched devices seen within the gone period, strongest signal first. */
    fun currentDevices(): List<SeenDevice> {
        val present = tracker.presentAddresses()
        return seen.entries
            .filter { it.key in present }
            .map { (address, s) ->
                SeenDevice(
                    label = s.entry.label,
                    address = address,
                    advertisedName = s.observation.scanRecordName ?: s.observation.cachedName,
                    rssi = s.observation.rssi,
                    lastSeenMillis = s.lastSeen,
                )
            }
            .sortedByDescending { it.rssi }
    }

    fun clear() {
        seen.clear()
        tracker.clear()
    }
}
