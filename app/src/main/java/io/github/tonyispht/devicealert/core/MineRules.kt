package io.github.tonyispht.devicealert.core

/**
 * "This is mine": a device the user marked as their own raises no alert (tracker alert, category watches,
 * type/vendor rules, address-prefix rules, new-device sound) unless a watch-list entry names it specifically.
 */
object MineRules {
    /** An entry that picks out one device on purpose: by its address or by its name. */
    fun isSpecific(entry: WatchEntry): Boolean = entry.matchType == MatchType.MAC || entry.matchType == MatchType.NAME

    /** The entries that may alert for a device; for one of the user's own devices, only the specific ones. */
    fun entriesFor(entries: List<WatchEntry>, isMine: Boolean): List<WatchEntry> =
        if (isMine) entries.filter(::isSpecific) else entries
}
