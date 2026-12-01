package io.github.tonyispht.devicealert.core

/** One hardware scan filter: a device name or a device address (never both, never empty). */
data class FilterSpec(val name: String? = null, val address: String? = null)

enum class NoScanReason { NO_ENTRIES, WAITING_FOR_SCREEN_ON }

/** What the scanner should be doing right now. */
sealed interface ScanPlan {
    /** Hardware-filtered scan with one real filter per exact entry. Works with the screen off. */
    data class Filtered(val filters: List<FilterSpec>) : ScanPlan

    /** Unfiltered scan with software matching. Only planned while the screen is on. */
    data object Broad : ScanPlan

    /** Nothing to scan. Not a failure. */
    data class None(val reason: NoScanReason) : ScanPlan
}

/**
 * Chooses the scan plan from the watch list and screen state.
 *
 * - No enabled entries: no scan, ever (an unfiltered background scan is never started for an empty list).
 * - Screen on: a broad scan with software matching if any enabled entry is a MAC entry (the public SDK can
 *   only filter public addresses, so a device with a random address would be missed), an address prefix entry
 *   (the filter API cannot match part of an address) or a loose name entry (contains / ignore-case). Otherwise a filtered scan.
 * - Screen off: only hardware filters (exact name and MAC entries). Loose name entries are skipped; if
 *   nothing is filterable the plan is [NoScanReason.WAITING_FOR_SCREEN_ON].
 */
object ScanPlanner {

    /** [trackerWatch]: the opt-in unknown-tracker alert wants a broad scan while the screen is on, even with no entries. */
    fun plan(entries: List<WatchEntry>, screenOn: Boolean, trackerWatch: Boolean = false): ScanPlan {
        val enabled = entries.filter { it.enabled }
        if (trackerWatch && screenOn) return ScanPlan.Broad
        if (enabled.isEmpty()) return ScanPlan.None(NoScanReason.NO_ENTRIES)

        if (screenOn && enabled.any { it.matchType == MatchType.MAC || it.needsSoftwareMatching }) {
            return ScanPlan.Broad
        }
        val filters = filterSpecs(enabled)
        return if (filters.isEmpty()) ScanPlan.None(NoScanReason.WAITING_FOR_SCREEN_ON) else ScanPlan.Filtered(filters)
    }

    /** Distinct hardware filters for the filterable entries, in a stable order so equal lists compare equal. */
    fun filterSpecs(entries: List<WatchEntry>): List<FilterSpec> =
        entries.asSequence()
            .filter { it.enabled }
            .mapNotNull { entry ->
                when (entry.matchType) {
                    MatchType.MAC -> MacAddress.normalize(entry.matchValue)?.let { FilterSpec(address = it) }
                    MatchType.MAC_PREFIX -> null // the scan filter API cannot match part of an address
                    MatchType.DEVICE_RULE -> null // needs the device database, so it is matched in code
                    MatchType.NAME ->
                        if (entry.needsSoftwareMatching || entry.matchValue.isEmpty()) null
                        else FilterSpec(name = entry.matchValue)
                }
            }
            .distinct()
            .sortedWith(compareBy({ it.address ?: "" }, { it.name ?: "" }))
            .toList()

    /** Number of hardware filters a screen-off scan needs. Many phones support only a few. */
    fun hardwareFilterCount(entries: List<WatchEntry>): Int = filterSpecs(entries).size

    const val FILTER_WARNING_THRESHOLD = 8
}
