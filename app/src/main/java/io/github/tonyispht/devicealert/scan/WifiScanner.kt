package io.github.tonyispht.devicealert.scan

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import io.github.tonyispht.devicealert.core.WifiSighting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Why a Wi-Fi scan cannot run right now. */
enum class WifiScanProblem { NO_LOCATION_PERMISSION, LOCATION_OFF, WIFI_OFF }

/**
 * Lists nearby Wi-Fi access points while started.
 *
 * Android allows a foreground app four scan requests every two minutes, so a new scan is asked for every
 * [SCAN_INTERVAL_MILLIS]. Results of scans the phone makes for itself or for other apps are picked up too.
 * Needs ACCESS_FINE_LOCATION and location services on; no connection is made to any network.
 */
class WifiScanner(context: Context, private val scope: CoroutineScope) {
    private val appContext = context.applicationContext
    private val wifi: WifiManager? = appContext.getSystemService(WifiManager::class.java)
    private var loop: Job? = null
    private var receiver: BroadcastReceiver? = null

    /** Time of the last scan request Android accepted, from [System.currentTimeMillis]; 0 if none. */
    var lastScanAccepted: Long = 0L
        private set

    fun problem(): WifiScanProblem? = when {
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED ->
            WifiScanProblem.NO_LOCATION_PERMISSION
        !ScanSupport.isLocationServicesOn(appContext) -> WifiScanProblem.LOCATION_OFF
        wifi == null || !(wifi.isWifiEnabled || wifi.isScanAlwaysAvailable) -> WifiScanProblem.WIFI_OFF
        else -> null
    }

    /** Starts scanning; [onResults] is called on the main thread with every set of results. */
    fun start(
        intervalMillis: Long = SCAN_INTERVAL_MILLIS,
        shouldRequestScan: () -> Boolean = { true },
        onResults: (List<WifiSighting>) -> Unit,
    ) {
        stop()
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                onResults(readResults())
            }
        }
        receiver = r
        ContextCompat.registerReceiver(
            appContext, r, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        loop = scope.launch {
            // Show what the phone already knows at once, then keep asking for fresh scans.
            onResults(readResults())
            while (isActive) {
                if (shouldRequestScan()) requestScan()
                delay(intervalMillis)
            }
        }
    }

    fun stop() {
        loop?.cancel()
        loop = null
        receiver?.let { runCatching { appContext.unregisterReceiver(it) } }
        receiver = null
    }

    @SuppressLint("MissingPermission") // checked in problem() and caught below
    @Suppress("DEPRECATION") // startScan is deprecated but still the only way to ask for a fresh scan.
    private fun requestScan() {
        if (problem() != null) return
        val accepted = try {
            wifi?.startScan() == true
        } catch (_: SecurityException) {
            false
        }
        if (accepted) lastScanAccepted = System.currentTimeMillis()
    }

    @SuppressLint("MissingPermission") // checked on the first line
    private fun readResults(): List<WifiSighting> {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }
        val results = try {
            wifi?.scanResults.orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }
        return results.mapNotNull { r ->
            val bssid = r.BSSID ?: return@mapNotNull null
            WifiSighting(
                bssid = bssid, ssid = ssidOf(r), rssi = r.level, frequencyMhz = r.frequency,
                ageMillis = (android.os.SystemClock.elapsedRealtime() - r.timestamp / 1000).coerceAtLeast(0L),
            )
        }
    }

    companion object {
        const val SCAN_INTERVAL_MILLIS = 32_000L

        /** The monitoring service asks less often: Android allows a background app about one scan per 30 minutes. */
        const val BACKGROUND_INTERVAL_MILLIS = 120_000L

        @Suppress("DEPRECATION")
        private fun ssidOf(r: ScanResult): String {
            val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                r.wifiSsid?.toString() ?: ""
            } else {
                r.SSID ?: ""
            }
            return cleanSsid(raw)
        }

        /** Android quotes names that are valid text and returns others as hex; "<unknown ssid>" means hidden. */
        fun cleanSsid(raw: String): String {
            val s = raw.trim()
            if (s == WifiManager.UNKNOWN_SSID) return ""
            return if (s.length >= 2 && s.startsWith("\"") && s.endsWith("\"")) s.substring(1, s.length - 1) else s
        }
    }
}
