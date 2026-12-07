package io.github.tonyispht.devicealert.core

/** A new detection that should alert. [address] is normalized. */
data class Detection(
    val entry: WatchEntry,
    val address: String,
    val advertisedName: String?,
    val rssi: Int,
    val kind: AlertKind = AlertKind.WATCH,
    /** Plain-words reasons, shown on the "Why did this alert?" screen. */
    val why: List<String> = emptyList(),
    /** The devices behind the alert: addresses, or cluster evidence keys. */
    val keys: List<String> = listOf(address),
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
    /** Identifies a device from its advertisement; used only when a device rule is on the list. */
    private val identify: ((Observation) -> io.github.tonyispht.devicealert.core.devicedb.DeviceIdentity)? = null,
) {
    /**
     * Devices the user marked "this is mine". They only alert through an entry that names them specifically
     * (by address or by name); category, type, vendor and address-prefix rules skip them. See [MineRules].
     */
    var mine: IgnoredDevices = IgnoredDevices()

    private class Seen(var observation: Observation, var entry: WatchEntry, var lastSeen: Long, val address: String)

    private val seen = HashMap<String, Seen>()

    var entries: List<WatchEntry> = emptyList()
        private set

    fun setEntries(newEntries: List<WatchEntry>) {
        entries = newEntries
        // Drop devices that no longer match anything on the list.
        seen.entries.removeAll { DeviceMatcher.primaryMatch(entries, it.value.observation) == null }
    }

    /** Returns a [Detection] when this sighting should alert, otherwise null. */
    fun process(rawObservation: Observation): Detection? {
        val observation = enrich(rawObservation)
        val address = MacAddress.normalize(observation.address) ?: observation.address.uppercase()
        val pool = MineRules.entriesFor(entries, mine.contains(address))
        val entry = DeviceMatcher.primaryMatch(pool, observation) ?: return null
        // A device rule alerts once per cooldown for the rule, not per address: random addresses keep changing.
        val key = when {
            CategoryWatch.isCategoryEntry(entry) -> "CAT:${entry.id}:$address" // every device in the category alerts on its own
            entry.matchType == MatchType.DEVICE_RULE -> "RULE:${entry.id}"
            else -> address
        }
        val now = clock.nowMillis()
        val previous = seen[key]
        if (previous == null) seen[key] = Seen(observation, entry, now, address)
        else {
            previous.observation = observation
            previous.entry = entry
            previous.lastSeen = now
        }
        val decision = tracker.onSighting(key, entry.cooldownSeconds * 1000L)
        if (decision != AlertDecision.ALERT) return null
        return Detection(
            entry = entry,
            address = address,
            advertisedName = observation.scanRecordName ?: observation.cachedName,
            rssi = observation.rssi,
            why = watchReasons(entry, observation),
        )
    }

    private fun enrich(o: Observation): Observation {
        val id = identify ?: return o
        if (entries.none { it.enabled && it.matchType == MatchType.DEVICE_RULE }) return o
        val identity = id(o)
        return o.copy(identityTitle = identity.title, identityVendor = identity.vendor, identityType = identity.type)
    }

    /** Matched devices seen within the gone period, strongest signal first. */
    fun currentDevices(): List<SeenDevice> {
        val present = tracker.presentAddresses()
        return seen.entries
            .filter { it.key in present }
            .map { (address, s) ->
                SeenDevice(
                    label = s.entry.label,
                    address = s.address,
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
