package io.github.tonyispht.devicealert.service

import io.github.tonyispht.devicealert.core.SeenDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ScannerStatus {
    /** Service not running, or running but no scan is wanted yet. */
    STOPPED,
    SCANNING_FILTERED,
    SCANNING_BROAD,
    NO_ENTRIES,
    WAITING_FOR_SCREEN_ON,
    BLUETOOTH_OFF,
    PERMISSION_MISSING,
    LOCATION_OFF,
    RATE_LIMITED,
    RETRYING,
    HARDWARE_LIMIT,
}

data class LastDetection(val label: String, val address: String, val advertisedName: String?, val rssi: Int, val wallTimeMillis: Long)

/** Everything the UI and notification show about monitoring. Held in memory; it dies with the process. */
data class MonitoringSnapshot(
    val serviceRunning: Boolean = false,
    val scanner: ScannerStatus = ScannerStatus.STOPPED,
    val enabledEntryCount: Int = 0,
    val devices: List<SeenDevice> = emptyList(),
    val lastDetection: LastDetection? = null,
    // Diagnostics
    val lastScanStartWallMillis: Long? = null,
    val lastResultWallMillis: Long? = null,
    val scanRestartCount: Int = 0,
    val lastError: String? = null,
)

/** Process-wide holder written by the service and read by the UI. */
class MonitoringState {
    private val _snapshot = MutableStateFlow(MonitoringSnapshot())
    val snapshot: StateFlow<MonitoringSnapshot> = _snapshot.asStateFlow()

    fun update(transform: (MonitoringSnapshot) -> MonitoringSnapshot) = _snapshot.update(transform)
}
