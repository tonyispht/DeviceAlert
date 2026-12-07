package io.github.tonyispht.devicealert.core

/** What raised an alert. Stored with the history row so the app can explain it later. */
enum class AlertKind(val title: String) {
    WATCH("Watch list"),
    WIFI("Watched car network"),
    TRACKER("Tracker alert"),
    GUARD("Guard"),
    CLUSTER("Cluster"),
    CLUSTER_QUIET("Cluster (quiet, no sound)"),
    SENSOR("Sensor alert");

    companion object {
        /** Rows from before the kind was stored have none; they were nearly all watch-list alerts. */
        fun parse(name: String?): AlertKind = entries.firstOrNull { it.name == name } ?: WATCH
    }
}

/** What can be done about one alert besides silencing and snoozing it. */
enum class AlertAction(val label: String) {
    LOCATE("Locate"),
    MINE("This is mine"),
    NOT_THIS("Not this"),
    QUIET_CLUSTER("Make this cluster quiet"),
    DISABLE_ENTRY("Turn off this watch entry"),
    DISABLE_CATEGORY("Stop watching this category"),
    DISABLE_SENSOR_RULE("Turn off this sensor alert"),
}

object AlertActionPlan {
    /** Everything offered on the "Why did this alert?" screen. [keys] are the devices behind the alert. */
    fun forDetails(kind: AlertKind, entryId: Long, keys: List<String>): List<AlertAction> {
        val device = keys.any { MacAddress.normalize(it) != null }
        return when (kind) {
            AlertKind.WATCH -> buildList {
                if (device) add(AlertAction.LOCATE)
                if (device) add(AlertAction.MINE)
                if (entryId > 0) add(AlertAction.DISABLE_ENTRY)
                else if (categoryOf(entryId) != null) add(AlertAction.DISABLE_CATEGORY)
            }
            AlertKind.WIFI -> if (entryId > 0) listOf(AlertAction.DISABLE_ENTRY) else emptyList()
            AlertKind.TRACKER, AlertKind.GUARD -> if (device) listOf(AlertAction.LOCATE, AlertAction.MINE) else emptyList()
            AlertKind.CLUSTER -> listOf(AlertAction.NOT_THIS, AlertAction.QUIET_CLUSTER)
            AlertKind.CLUSTER_QUIET -> listOf(AlertAction.NOT_THIS)
            AlertKind.SENSOR -> listOf(AlertAction.DISABLE_SENSOR_RULE)
        }
    }

    /** The one extra button on the notification; Android shows three and two are Silence and Snooze. */
    fun forNotification(kind: AlertKind, entryId: Long, keys: List<String>): AlertAction? {
        val offered = forDetails(kind, entryId, keys)
        val preferred = when (kind) {
            AlertKind.WATCH -> AlertAction.LOCATE
            AlertKind.TRACKER, AlertKind.GUARD -> AlertAction.MINE
            AlertKind.CLUSTER -> AlertAction.NOT_THIS
            else -> null
        }
        return preferred?.takeIf { it in offered }
    }

    fun categoryOf(entryId: Long): DeviceCategory? =
        DeviceCategory.entries.firstOrNull { CategoryWatch.FIRST_ID - it.ordinal == entryId }

    fun sensorRuleOf(entryId: Long): Long? = (SensorRules.entryIdFor(0) - entryId).takeIf { it in 1..999 }
}

/** The plain-words reasons for a watch-list match. */
fun watchReasons(entry: WatchEntry, observation: Observation): List<String> = buildList {
    add(
        when {
            CategoryWatch.isCategoryEntry(entry) -> "You watch a whole category: ${entry.label}"
            entry.matchType == MatchType.MAC -> "Its address is on your watch list as \"${entry.label}\""
            entry.matchType == MatchType.MAC_PREFIX -> "Its address starts with ${entry.matchValue} (\"${entry.label}\")"
            entry.matchType == MatchType.NAME -> "Its name matches \"${entry.matchValue}\" (\"${entry.label}\")"
            else -> "It matches your device rule \"${entry.label}\""
        },
    )
    add("Signal ${observation.rssi} dBm" + (entry.minRssi?.let { " (your limit is $it dBm)" } ?: ""))
    add("It was heard for the first time, or came back after being away")
}
