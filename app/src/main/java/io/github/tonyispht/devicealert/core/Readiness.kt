package io.github.tonyispht.devicealert.core

enum class ReadinessId {
    WATCH_LIST,
    BLUETOOTH_SCAN,
    LOCATION_PERMISSION,
    BLUETOOTH_ON,
    LOCATION_SERVICES,
    BLUETOOTH_CONNECT,
    NOTIFICATIONS,
    BACKGROUND_LOCATION,
    BATTERY,
    ALARM_VOLUME,
    DO_NOT_DISTURB,
    EXACT_ALARM,
}

/** One line of the Home checklist. Required items block Start; the others only reduce reliability. */
data class ReadinessItem(val id: ReadinessId, val ok: Boolean, val required: Boolean)

object Readiness {
    fun canStart(items: List<ReadinessItem>): Boolean = items.filter { it.required }.all { it.ok }

    fun problems(items: List<ReadinessItem>): List<ReadinessItem> = items.filter { !it.ok }
}
