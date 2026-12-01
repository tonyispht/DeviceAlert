package io.github.tonyispht.devicealert.scan

import android.annotation.SuppressLint
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import io.github.tonyispht.devicealert.core.Clock
import io.github.tonyispht.devicealert.core.ScanRateLimiter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class NearbyDevice(
    val address: String,
    val name: String?,
    val rssi: Int,
    val lastSeenMillis: Long,
    val firstSeenMillis: Long = lastSeenMillis,
)

enum class NearbyStatus { IDLE, SCANNING, PERMISSION_MISSING, BLUETOOTH_OFF, LOCATION_OFF, RATE_LIMITED, FAILED }

/**
 * Unfiltered scan for the Scan nearby screen. Runs only while that screen is visible (the caller starts and
 * stops it) and uses the same shared rate limiter as monitoring. Runs on the main thread.
 */
class NearbyScanner(
    private val context: Context,
    private val scope: CoroutineScope,
    private val rateLimiter: ScanRateLimiter,
    private val clock: Clock,
) {
    private val _devices = MutableStateFlow<List<NearbyDevice>>(emptyList())
    val devices: StateFlow<List<NearbyDevice>> = _devices.asStateFlow()

    private val _status = MutableStateFlow(NearbyStatus.IDLE)
    val status: StateFlow<NearbyStatus> = _status.asStateFlow()

    private val found = HashMap<String, NearbyDevice>()
    private var callback: ScanCallback? = null
    private var pruneJob: Job? = null

    @SuppressLint("MissingPermission")
    fun start() {
        if (callback != null) return
        val blocker = when {
            !ScanSupport.hasScanPermission(context) || !ScanSupport.hasFineLocation(context) -> NearbyStatus.PERMISSION_MISSING
            !ScanSupport.isBluetoothOn(context) -> NearbyStatus.BLUETOOTH_OFF
            !ScanSupport.isLocationServicesOn(context) -> NearbyStatus.LOCATION_OFF
            else -> null
        }
        if (blocker != null) {
            _status.value = blocker
            return
        }
        if (!rateLimiter.tryAcquire()) {
            _status.value = NearbyStatus.RATE_LIMITED
            return
        }
        val scanner = ScanSupport.adapter(context)?.bluetoothLeScanner
        if (scanner == null) {
            _status.value = NearbyStatus.BLUETOOTH_OFF
            return
        }
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val obs = ScanSupport.toObservation(result)
                val address = obs.address
                found[address] = NearbyDevice(
                    address = address,
                    name = obs.scanRecordName ?: obs.cachedName,
                    rssi = obs.rssi,
                    lastSeenMillis = clock.nowMillis(),
                    firstSeenMillis = found[address]?.firstSeenMillis ?: clock.nowMillis(),
                )
                publish()
            }

            override fun onScanFailed(errorCode: Int) {
                callback = null
                _status.value = NearbyStatus.FAILED
            }
        }
        try {
            scanner.startScan(
                null,
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
                cb,
            )
        } catch (e: SecurityException) {
            _status.value = NearbyStatus.PERMISSION_MISSING
            return
        } catch (e: IllegalStateException) {
            _status.value = NearbyStatus.FAILED
            return
        }
        callback = cb
        _status.value = NearbyStatus.SCANNING
        pruneJob = scope.launch {
            while (isActive) {
                delay(PRUNE_PERIOD_MILLIS)
                val cutoff = clock.nowMillis() - STALE_AFTER_MILLIS
                found.entries.removeAll { it.value.lastSeenMillis < cutoff }
                publish()
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        pruneJob?.cancel()
        pruneJob = null
        val cb = callback
        callback = null
        if (cb != null) {
            try {
                ScanSupport.adapter(context)?.bluetoothLeScanner?.stopScan(cb)
            } catch (e: Exception) {
                // Bluetooth turned off or permission revoked; nothing left to stop.
            }
        }
        if (_status.value == NearbyStatus.SCANNING) _status.value = NearbyStatus.IDLE
    }

    fun clear() {
        found.clear()
        publish()
    }

    private fun publish() {
        _devices.value = found.values.sortedByDescending { it.rssi }
    }

    private companion object {
        const val PRUNE_PERIOD_MILLIS = 5_000L
        const val STALE_AFTER_MILLIS = 30_000L
    }
}
