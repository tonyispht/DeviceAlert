package io.github.tonyispht.devicealert.core

/** One hardware scan filter: exactly one of a name, an address, a company id, a service id or service data. */
data class FilterSpec(
    val name: String? = null,
    val address: String? = null,
    val manufacturerId: Int? = null,
    /** 16-bit service id in the advertised service list, four hex digits. */
    val serviceId: String? = null,
    /** 16-bit service id that carries service data, four hex digits. */
    val serviceDataId: String? = null,
    /** With [serviceDataId]: the first data byte must equal this under [firstByteMask]. A zero mask accepts any data. */
    val firstByte: Int = 0,
    val firstByteMask: Int = 0,
)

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

    /** [guard]: the Guard needs to hear everything, or with the screen off at least the big makers. [trackerWatch]: the opt-in unknown-tracker alert wants a broad scan while the screen is on, even with no entries. */
    fun plan(
        entries: List<WatchEntry>,
        screenOn: Boolean,
        trackerWatch: Boolean = false,
        trackerScreenOff: Boolean = false,
        newDeviceSound: Boolean = false,
        guard: Boolean = false,
        /** The map is recording where devices are heard. */
        recording: Boolean = false,
    ): ScanPlan {
        val enabled = entries.filter { it.enabled }
        // The new-device sound and the map are about devices that are not on the watch list, so filters would hide them.
        if ((trackerWatch || guard || newDeviceSound || recording) && screenOn) return ScanPlan.Broad
        val trackerFilters = if (trackerWatch && trackerScreenOff) TRACKER_FILTERS else emptyList()
        // Android does not deliver unfiltered scan results with the screen off, so the new-device sound and the map listen
        // through hardware filters for the biggest phone and accessory makers instead.
        val soundFilters = if ((newDeviceSound || guard || recording) && !screenOn) NEW_DEVICE_FILTERS else emptyList()
        // Most tags announce themselves with a service rather than a company id, so the Guard needs these as well.
        val guardFilters = if (guard && !screenOn) TRACKER_FILTERS else emptyList()
        if (enabled.isEmpty() && trackerFilters.isEmpty() && soundFilters.isEmpty() && guardFilters.isEmpty()) return ScanPlan.None(NoScanReason.NO_ENTRIES)

        if (screenOn && enabled.any { it.matchType == MatchType.MAC || it.needsSoftwareMatching }) {
            return ScanPlan.Broad
        }
        val filters = (filterSpecs(enabled) + trackerFilters + soundFilters + guardFilters).distinct().sortedWith(FILTER_ORDER)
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
                    // Matched in code with the device database; a company hint also gives a hardware filter for the screen-off scan.
                    MatchType.DEVICE_RULE -> DeviceRule.parse(entry.matchValue)?.companyId?.let { FilterSpec(manufacturerId = it) }
                    MatchType.NAME ->
                        if (entry.needsSoftwareMatching || entry.matchValue.isEmpty()) null
                        else FilterSpec(name = entry.matchValue)
                }
            }
            .distinct()
            .sortedWith(FILTER_ORDER)
            .toList()

    /** Number of hardware filters a screen-off scan needs. Many phones support only a few. */
    fun hardwareFilterCount(entries: List<WatchEntry>): Int = filterSpecs(entries).size

    private val FILTER_ORDER = compareBy<FilterSpec>(
        { it.address ?: "" }, { it.name ?: "" }, { it.manufacturerId ?: -1 }, { it.serviceId ?: "" }, { it.serviceDataId ?: "" },
    )

    /**
     * What the tracker alert listens for with the screen off: Apple (Find My) and Samsung company ids, Google Find Hub
     * frames (first byte 0x40 or 0x41, so ordinary Eddystone beacons are left out), SmartTag and Tile services.
     */
    val TRACKER_FILTERS = listOf(
        FilterSpec(manufacturerId = 0x004C), FilterSpec(manufacturerId = 0x0075),
        FilterSpec(serviceDataId = "feaa", firstByte = 0x40, firstByteMask = 0xFE),
        FilterSpec(serviceDataId = "fd5a"),
        FilterSpec(serviceDataId = "feed"), FilterSpec(serviceId = "feed"), FilterSpec(serviceId = "feec"),
    )

    /** Companies the screen-off new-device sound listens for: Apple, Samsung, Microsoft and Google. */
    val NEW_DEVICE_FILTERS = listOf(
        FilterSpec(manufacturerId = 0x004C), FilterSpec(manufacturerId = 0x0075),
        FilterSpec(manufacturerId = 0x0006), FilterSpec(manufacturerId = 0x00E0),
    )

    const val FILTER_WARNING_THRESHOLD = 8
}
