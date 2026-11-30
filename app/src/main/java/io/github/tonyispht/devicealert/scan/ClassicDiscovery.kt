package io.github.tonyispht.devicealert.scan

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.ContextCompat
import io.github.tonyispht.devicealert.core.ClassicDiscoveryPlan
import io.github.tonyispht.devicealert.core.Observation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Optional, off by default. Periodically runs Classic Bluetooth discovery (inquiry) and reports each device found
 * as an observation, so devices that never advertise over Bluetooth LE can still match the watch list.
 * Discovery is slow and drains battery, so it runs in short cycles and never while another discovery is active.
 * Matching is software only (same path as a broad LE scan). Everything about its behaviour with the screen off
 * is unverified; see docs/TESTING.md. Runs on the main thread.
 */
@SuppressLint("MissingPermission")
class ClassicDiscovery(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onObservation: (Observation) -> Unit,
    private val log: (String) -> Unit,
) {
    private var job: Job? = null
    private var registered = false
    private var screenOn = true
    private var finishedSignal: Job? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device = deviceFrom(intent) ?: return
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                    val name = intent.getStringExtra(BluetoothDevice.EXTRA_NAME)
                        ?: if (ScanSupport.hasConnectPermission(context)) runCatching { device.name }.getOrNull() else null
                    // Classic discovery reports a real signal strength; a missing value falls back to a weak one.
                    val signal = if (rssi == Short.MIN_VALUE.toInt()) -100 else rssi
                    onObservation(Observation(device.address, name, name, signal))
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> finishedSignal?.cancel()
            }
        }
    }

    /** Applies the current wish. Safe to call repeatedly. */
    fun update(shouldRun: Boolean, isScreenOn: Boolean) {
        screenOn = isScreenOn
        if (shouldRun && job == null) {
            register()
            job = scope.launch { loop() }
            log("classic discovery started")
        } else if (!shouldRun && job != null) {
            stop()
        }
    }

    fun shutdown() {
        if (job != null) stop()
        unregister()
    }

    private fun stop() {
        job?.cancel()
        job = null
        cancelDiscovery()
        log("classic discovery stopped")
    }

    private suspend fun loop() {
        while (scope.isActive) {
            runOneCycle()
            delay(ClassicDiscoveryPlan.intervalMillis(screenOn))
        }
    }

    private suspend fun runOneCycle() {
        val adapter = ScanSupport.adapter(context)
        if (adapter == null || !adapter.isEnabled || !ScanSupport.hasScanPermission(context) || !ScanSupport.hasFineLocation(context)) return
        if (adapter.isDiscovering) return
        if (!runCatching { adapter.startDiscovery() }.getOrDefault(false)) {
            log("classic discovery could not start")
            return
        }
        // Wait for the system's finished broadcast, but never longer than the cap.
        finishedSignal = scope.launch { delay(ClassicDiscoveryPlan.MAX_CYCLE_MILLIS) }
        finishedSignal?.join()
        cancelDiscovery()
    }

    private fun cancelDiscovery() {
        val adapter = ScanSupport.adapter(context) ?: return
        if (ScanSupport.hasScanPermission(context)) runCatching { if (adapter.isDiscovering) adapter.cancelDiscovery() }
    }

    private fun register() {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        registered = true
    }

    private fun unregister() {
        if (!registered) return
        runCatching { context.unregisterReceiver(receiver) }
        registered = false
    }

    private fun deviceFrom(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
}
