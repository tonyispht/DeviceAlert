package io.github.tonyispht.devicealert.core

/** MAC_PREFIX matches the first 2 to 5 bytes of the address, for example the manufacturer part CC:61:E5. */
enum class MatchType {
    MAC, NAME, MAC_PREFIX,

    /** Any device the database identifies as a type or vendor. [WatchEntry.matchValue] is `TYPE:<title>` or `VENDOR:<vendor>`. */
    DEVICE_RULE,
}

const val DEFAULT_COOLDOWN_SECONDS = 300
const val MAX_COOLDOWN_SECONDS = 86_400
const val MIN_RSSI_LOWER_BOUND = -127
const val MIN_RSSI_UPPER_BOUND = 0

/**
 * One entry on the watch list.
 *
 * For [MatchType.MAC], [matchValue] is a normalized address and the name flags are unused.
 * For [MatchType.NAME], matching is exact and case-sensitive unless [nameContains] or [nameIgnoreCase] is set.
 * [minRssi] is a lower signal bound in dBm; null means no limit.
 */
data class WatchEntry(
    val id: Long = 0,
    val label: String,
    val matchType: MatchType,
    val matchValue: String,
    val nameContains: Boolean = false,
    val nameIgnoreCase: Boolean = false,
    val cooldownSeconds: Int = DEFAULT_COOLDOWN_SECONDS,
    val soundUri: String? = null,
    val minRssi: Int? = null,
    val enabled: Boolean = true,
) {
    /**
     * True when this entry cannot use a hardware scan filter and needs software matching on a
     * broader scan, which only works reliably with the screen on.
     */
    val needsSoftwareMatching: Boolean
        get() = matchType == MatchType.MAC_PREFIX || matchType == MatchType.DEVICE_RULE || (matchType == MatchType.NAME && (nameContains || nameIgnoreCase || '*' in matchValue || '?' in matchValue))
}

/** What the scanner saw in one advertisement. Addresses are expected in any MAC form. */
data class Observation(
    val address: String,
    val scanRecordName: String?,
    val cachedName: String?,
    val rssi: Int,
    /** Manufacturer data (hex by company id) and service UUIDs, for identifying the device type. */
    val manufacturerHex: Map<Int, String> = emptyMap(),
    val serviceUuids: List<String> = emptyList(),
    /** Filled in from the device database when a rule entry needs it. */
    val identityTitle: String? = null,
    val identityVendor: String? = null,
    val identityType: String? = null,
)
