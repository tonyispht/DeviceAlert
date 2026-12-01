package io.github.tonyispht.devicealert.core

/**
 * Writes the watch list in the format [WatchListImport] reads: one device per line.
 *
 * - MAC and address prefix entries: `Label, value`, or just the value when the label is the default one.
 * - Name entries: the name only. The import format has no place for a separate label on a name entry, so a custom
 *   label is not exported for names.
 *
 * Only the device and its label are exported. Matching options (contains, ignore case), cooldown, minimum signal,
 * custom sound and the enabled switch are not, and imported entries get the defaults. A name that starts with `#`,
 * or that itself looks like a MAC address or address prefix, would be read differently on import.
 */
object WatchListExport {

    fun format(entries: List<WatchEntry>): String = buildString {
        appendLine("# DeviceAlert device list: one device per line (MAC, address prefix or name).")
        appendLine("# Lines starting with # are ignored. Label, value sets a label for a MAC or prefix.")
        for (entry in entries.sortedBy { it.label.lowercase() }) {
            val line = when (entry.matchType) {
                MatchType.NAME -> entry.matchValue
                MatchType.MAC -> withLabel(entry, defaultLabel = entry.matchValue)
                MatchType.MAC_PREFIX -> withLabel(entry, defaultLabel = entry.matchValue + ":*")
                MatchType.DEVICE_RULE -> "rule | ${entry.label.replace('|', ' ').trim()} | ${entry.matchValue}"
            }
            appendLine(line.replace('\n', ' '))
        }
    }

    private fun withLabel(entry: WatchEntry, defaultLabel: String): String {
        val label = entry.label.trim().replace(',', ' ')
        return if (label.isEmpty() || label.equals(defaultLabel, ignoreCase = true)) entry.matchValue else "$label, ${entry.matchValue}"
    }
}
