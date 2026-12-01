package io.github.tonyispht.devicealert.core

/** Decides whether an observation matches a watch list entry. Pure logic, no Android types. */
object DeviceMatcher {

    fun matches(entry: WatchEntry, observation: Observation): Boolean {
        if (!entry.enabled) return false
        entry.minRssi?.let { if (observation.rssi < it) return false }
        return when (entry.matchType) {
            MatchType.MAC -> {
                val wanted = MacAddress.normalize(entry.matchValue) ?: return false
                MacAddress.normalize(observation.address) == wanted
            }
            MatchType.MAC_PREFIX -> {
                val prefix = MacAddress.normalizePrefix(entry.matchValue) ?: return false
                MacAddress.hasPrefix(observation.address, prefix)
            }
            MatchType.NAME -> {
                if (entry.matchValue.isEmpty()) return false
                // Check both the advertised name and the cached device name when available.
                listOfNotNull(observation.scanRecordName, observation.cachedName)
                    .any { nameMatches(entry, it) }
            }
            MatchType.DEVICE_RULE -> {
                val rule = DeviceRule.parse(entry.matchValue) ?: return false
                if (rule.byCategory) return DeviceCategory.of(observation.identityType)?.name == rule.value
                val actual = if (rule.byVendor) observation.identityVendor else observation.identityTitle
                actual != null && actual.equals(rule.value, ignoreCase = true)
            }
        }
    }

    fun matchingEntries(entries: List<WatchEntry>, observation: Observation): List<WatchEntry> =
        entries.filter { matches(it, observation) }

    /**
     * When one device matches several entries (for example one MAC entry and one name entry) it must
     * alert once. The primary entry is the MAC entry if there is one, otherwise the matching entry
     * with the lowest id. Its label and cooldown are used.
     */
    fun primaryMatch(entries: List<WatchEntry>, observation: Observation): WatchEntry? =
        matchingEntries(entries, observation)
            .sortedWith(compareBy<WatchEntry> { rank(it.matchType) }.thenBy { it.id })
            .firstOrNull()

    // Exact address first, then address prefix, then name.
    private fun rank(type: MatchType) = when (type) {
        MatchType.MAC -> 0
        MatchType.MAC_PREFIX -> 1
        MatchType.NAME -> 2
        MatchType.DEVICE_RULE -> 3
    }

    private fun nameMatches(entry: WatchEntry, name: String): Boolean = when {
        entry.nameContains -> name.contains(entry.matchValue, ignoreCase = entry.nameIgnoreCase)
        else -> name.equals(entry.matchValue, ignoreCase = entry.nameIgnoreCase)
    }
}
