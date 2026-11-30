package io.github.tonyispht.devicealert.scan

import android.annotation.SuppressLint
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import io.github.tonyispht.devicealert.core.Backoff
import io.github.tonyispht.devicealert.core.Clock
import io.github.tonyispht.devicealert.core.NoScanReason
import io.github.tonyispht.devicealert.core.Observation
import io.github.tonyispht.devicealert.core.ScanModeSetting
import io.github.tonyispht.devicealert.core.ScanPlan
import io.github.tonyispht.devicealert.core.ScanRateLimiter
import io.github.tonyispht.devicealert.core.ScanWatchdog
import io.github.tonyispht.devicealert.core.WatchdogAction
import io.github.tonyispht.devicealert.service.MonitoringState
import io.github.tonyispht.devicealert.service.ScannerStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Owns the BLE scan for monitoring. Everything runs on the main thread (the scope must use the main
 * dispatcher), so the rate limiter and counters need no locking.
 *
 * Every scan start goes through the shared [rateLimiter]. A running scan is restarted about every 4 minutes
 * because Android can quietly downgrade long scans. A watchdog restarts a scan that stopped unexpectedly.
 * Failures back off exponentially. "No results" is never treated as a failure.
 */
class BleScanController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val rateLimiter: ScanRateLimiter,
    private val monoClock: Clock,
    private val state: MonitoringState,
    private val onObservation: (Observation) -> Unit,
    private val wallClock: () -> Long = System::currentTimeMillis,
) {
    private var plan: ScanPlan = ScanPlan.None(NoScanReason.NO_ENTRIES)
    private var mode: ScanModeSetting = ScanModeSetting.BALANCED
    private var screenOn: Boolean = true

    private var callback: ScanCallback? = null
    private var scanner: BluetoothLeScanner? = null
    private var runningPlan: ScanPlan? = null
    private var runningMode: ScanModeSetting? = null
    private var lastStartMono = 0L

    private var restartJob: Job? = null
    private var retryJob: Job? = null
    private var watchdogJob: Job? = null
    private val backoff = Backoff()

    /** Set when the chip refused our hardware filters; broad scanning is used while the screen is on. */
    private var hardwareLimitHit = false
    private var hardwareLimitPlan: ScanPlan? = null

    val isScanning: Boolean get() = callback != null

    fun start() {
        if (watchdogJob?.isActive == true) return
        watchdogJob = scope.launch {
            while (isActive) {
                delay(WATCHDOG_PERIOD_MILLIS)
                runWatchdog()
            }
        }
    }

    fun shutdown() {
        watchdogJob?.cancel()
        restartJob?.cancel()
        retryJob?.cancel()
        stopScan()
    }

    /** Sets what to scan for. Does nothing if the running scan already matches [newPlan] and [newMode]. */
    fun setPlan(newPlan: ScanPlan, newMode: ScanModeSetting, isScreenOn: Boolean) {
        screenOn = isScreenOn
        if (newPlan != plan) {
            hardwareLimitHit = false
            hardwareLimitPlan = null
            backoff.reset()
        }
        plan = newPlan
        mode = newMode
        apply(force = false)
    }

    /** Re-checks Bluetooth, permission and location state, for example after a system broadcast. */
    fun onEnvironmentChanged() = apply(force = false)

    private fun blocker(): ScannerStatus? = when {
        !ScanSupport.hasScanPermission(context) -> ScannerStatus.PERMISSION_MISSING
        !ScanSupport.isBluetoothOn(context) -> ScannerStatus.BLUETOOTH_OFF
        !ScanSupport.hasFineLocation(context) -> ScannerStatus.PERMISSION_MISSING
        !ScanSupport.isLocationServicesOn(context) -> ScannerStatus.LOCATION_OFF
        else -> null
    }

    /**
     * Normally the planned scan. If the chip refused our hardware filters, fall back to a broad software-matched
     * scan, but only while the screen is on; with the screen off there is nothing safe to run.
     */
    private fun effectivePlan(): ScanPlan =
        if (hardwareLimitHit && plan == hardwareLimitPlan && plan is ScanPlan.Filtered) {
            if (screenOn) ScanPlan.Broad else ScanPlan.None(NoScanReason.WAITING_FOR_SCREEN_ON)
        } else {
            plan
        }

    private fun shouldBeScanning(): Boolean = blocker() == null && effectivePlan() !is ScanPlan.None

    private fun apply(force: Boolean) {
        val blocked = blocker()
        val wanted = effectivePlan()
        if (blocked != null) {
            stopScan()
            retryJob?.cancel()
            setStatus(blocked)
            return
        }
        if (wanted is ScanPlan.None) {
            stopScan()
            retryJob?.cancel()
            setStatus(
                when {
                    wanted.reason == NoScanReason.NO_ENTRIES -> ScannerStatus.NO_ENTRIES
                    hardwareLimitHit -> ScannerStatus.HARDWARE_LIMIT
                    else -> ScannerStatus.WAITING_FOR_SCREEN_ON
                },
            )
            return
        }
        if (!force && isScanning && runningPlan == wanted && runningMode == mode) return
        startScan(wanted, force)
    }

    @SuppressLint("MissingPermission")
    private fun startScan(wanted: ScanPlan, forced: Boolean) {
        retryJob?.cancel()
        stopScan()
        if (!rateLimiter.tryAcquire()) {
            val wait = rateLimiter.millisUntilAllowed() + 100
            setStatus(ScannerStatus.RATE_LIMITED)
            scheduleRetry(wait)
            return
        }
        val bleScanner = ScanSupport.adapter(context)?.bluetoothLeScanner
        if (bleScanner == null) {
            setStatus(ScannerStatus.BLUETOOTH_OFF)
            return
        }
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (callback !== this) return
                state.update { it.copy(lastResultWallMillis = wallClock()) }
                onObservation(ScanSupport.toObservation(result))
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                if (callback !== this) return
                results.forEach { onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES, it) }
            }

            override fun onScanFailed(errorCode: Int) {
                if (callback !== this) return
                handleFailure(errorCode)
            }
        }
        try {
            val settings = ScanSupport.toScanSettings(mode)
            when (wanted) {
                is ScanPlan.Filtered -> bleScanner.startScan(ScanSupport.toScanFilters(wanted.filters), settings, cb)
                ScanPlan.Broad -> bleScanner.startScan(null, settings, cb)
                is ScanPlan.None -> return
            }
        } catch (e: SecurityException) {
            state.update { it.copy(lastError = "Permission denied starting scan") }
            setStatus(ScannerStatus.PERMISSION_MISSING)
            return
        } catch (e: IllegalStateException) {
            fail("Could not start scan: ${e.javaClass.simpleName}")
            return
        } catch (e: IllegalArgumentException) {
            fail("Could not start scan: ${e.javaClass.simpleName}")
            return
        }
        callback = cb
        scanner = bleScanner
        runningPlan = wanted
        runningMode = mode
        val now = monoClock.nowMillis()
        if (now - lastStartMono >= BACKOFF_RESET_AFTER_MILLIS && lastStartMono != 0L) backoff.reset()
        lastStartMono = now
        state.update {
            it.copy(
                lastScanStartWallMillis = wallClock(),
                scanRestartCount = if (forced) it.scanRestartCount + 1 else it.scanRestartCount,
            )
        }
        setStatus(if (wanted is ScanPlan.Broad) ScannerStatus.SCANNING_BROAD else ScannerStatus.SCANNING_FILTERED)
        scheduleRestart()
    }

    @SuppressLint("MissingPermission")
    private fun stopScan() {
        restartJob?.cancel()
        val cb = callback ?: return
        callback = null
        runningPlan = null
        runningMode = null
        try {
            scanner?.stopScan(cb)
        } catch (e: Exception) {
            // Bluetooth may already be off or the permission revoked; there is nothing left to stop.
        }
        scanner = null
    }

    private fun scheduleRestart() {
        restartJob?.cancel()
        restartJob = scope.launch {
            delay(ScanWatchdog.RESTART_INTERVAL_MILLIS)
            if (shouldBeScanning()) apply(force = true)
        }
    }

    private fun scheduleRetry(delayMillis: Long) {
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(delayMillis)
            retryJob = null
            apply(force = true)
        }
    }

    private fun handleFailure(code: Int) {
        val text = ScanSupport.failureText(code)
        state.update { it.copy(lastError = text) }
        stopScan()
        when (code) {
            ScanCallback.SCAN_FAILED_OUT_OF_HARDWARE_RESOURCES -> {
                hardwareLimitHit = true
                hardwareLimitPlan = plan
                setStatus(ScannerStatus.HARDWARE_LIMIT)
                // Retry now with the broad fallback (only valid while the screen is on).
                scheduleRetry(backoff.nextDelayMillis())
            }
            ScanCallback.SCAN_FAILED_SCANNING_TOO_FREQUENTLY -> {
                setStatus(ScannerStatus.RATE_LIMITED)
                scheduleRetry(RATE_LIMIT_RECOVERY_MILLIS)
            }
            else -> {
                setStatus(ScannerStatus.RETRYING)
                scheduleRetry(backoff.nextDelayMillis())
            }
        }
    }

    private fun fail(message: String) {
        state.update { it.copy(lastError = message) }
        setStatus(ScannerStatus.RETRYING)
        scheduleRetry(backoff.nextDelayMillis())
    }

    private fun runWatchdog() {
        val action = ScanWatchdog.decide(
            shouldBeScanning = shouldBeScanning(),
            isScanning = isScanning,
            retryPending = retryJob?.isActive == true,
            millisSinceLastStart = monoClock.nowMillis() - lastStartMono,
        )
        if (action == WatchdogAction.RESTART) apply(force = true)
    }

    private fun setStatus(status: ScannerStatus) = state.update { it.copy(scanner = status) }

    private companion object {
        const val WATCHDOG_PERIOD_MILLIS = 60_000L
        const val BACKOFF_RESET_AFTER_MILLIS = 60_000L
        const val RATE_LIMIT_RECOVERY_MILLIS = 31_000L
    }
}
