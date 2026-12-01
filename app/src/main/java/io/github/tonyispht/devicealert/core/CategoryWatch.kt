package io.github.tonyispht.devicealert.core

/** "Watch everything of a kind" mode: the chosen categories become extra rules next to the watch list. */
object CategoryWatch {
    const val FIRST_ID = -1000L

    fun isCategoryEntry(entry: WatchEntry) = entry.id <= FIRST_ID

    /** One rule per chosen category. They are never stored in the watch list and use negative ids. */
    fun entries(names: Set<String>): List<WatchEntry> =
        DeviceCategory.entries.filter { it.name in names }.map { c ->
            WatchEntry(
                id = FIRST_ID - c.ordinal,
                label = "Any " + c.label.lowercase(),
                matchType = MatchType.DEVICE_RULE,
                matchValue = DeviceRule(false, c.name, byCategory = true).encode(),
                cooldownSeconds = 120,
            )
        }
}
