package io.github.tonyispht.devicealert.scan

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

sealed interface RingResult {
    data object Ringing : RingResult
    data class Unsupported(val reason: String) : RingResult
    data class Failed(val reason: String) : RingResult
}

/**
 * Makes a device beep through the standard Immediate Alert service (0x1802, Alert Level 0x2A06). Keyfobs, some trackers and
 * some watches follow this; AirTag, Tile and Fast Pair devices do not. The connection stays open while the device rings and
 * [stop] sends "no alert" and disconnects. Untested on hardware.
 */
class RingSession(private val context: Context) {
    private var gatt: BluetoothGatt? = null
    private var alertChar: BluetoothGattCharacteristic? = null

    val isRinging: Boolean get() = gatt != null && alertChar != null

    @SuppressLint("MissingPermission")
    suspend fun start(address: String): RingResult {
        if (isRinging) return RingResult.Ringing
        if (!ScanSupport.hasConnectPermission(context)) return RingResult.Failed("Bluetooth connect permission is not granted")
        val adapter = ScanSupport.adapter(context) ?: return RingResult.Failed("Bluetooth is not available")
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return RingResult.Failed("Not a valid address")

        val connected = CompletableDeferred<Boolean>()
        val discovered = CompletableDeferred<Boolean>()
        val written = CompletableDeferred<Int>()
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    connected.complete(true)
                    g.discoverServices()
                } else {
                    connected.complete(false)
                    discovered.complete(false)
                    written.complete(status)
                    if (gatt === g) { gatt = null; alertChar = null }
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                discovered.complete(status == BluetoothGatt.GATT_SUCCESS)
            }

            override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                written.complete(status)
            }
        }
        val g = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE) ?: return RingResult.Failed("Could not start a connection")
        if (withTimeoutOrNull(12_000) { connected.await() } != true) {
            close(g)
            return RingResult.Failed("Could not connect. The device may not allow connections, may be connected to another phone, or is out of range.")
        }
        if (withTimeoutOrNull(10_000) { discovered.await() } != true) {
            close(g)
            return RingResult.Failed("Connected, but the service list could not be read")
        }
        val c = g.getService(IMMEDIATE_ALERT)?.getCharacteristic(ALERT_LEVEL)
        if (c == null) {
            close(g)
            return RingResult.Unsupported("This device has no Immediate Alert service, so it cannot be made to ring from here. AirTag, Tile and Fast Pair devices use their own apps for that.")
        }
        gatt = g
        alertChar = c
        val status = write(g, c, HIGH_ALERT) { written }
        return if (status == null || status == BluetoothGatt.GATT_SUCCESS) RingResult.Ringing else {
            close(g)
            gatt = null
            alertChar = null
            RingResult.Failed(if (status == 5 || status == 15) "The device needs pairing before it will ring" else "The device refused the ring request (code $status)")
        }
    }

    /** Sends "no alert" and disconnects. Safe to call when nothing is ringing. */
    @SuppressLint("MissingPermission")
    suspend fun stop() {
        val g = gatt ?: return
        val c = alertChar
        if (c != null) {
            val done = CompletableDeferred<Int>()
            write(g, c, NO_ALERT) { done }
        }
        gatt = null
        alertChar = null
        close(g)
    }

    @SuppressLint("MissingPermission")
    private suspend fun write(g: BluetoothGatt, c: BluetoothGattCharacteristic, level: Byte, wait: () -> CompletableDeferred<Int>): Int? {
        val bytes = byteArrayOf(level)
        val started = if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(c, bytes, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) == android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                c.value = bytes
                g.writeCharacteristic(c)
            }
        }
        if (!started) return -1
        // Write-without-response may not report back; treat silence as sent.
        return withTimeoutOrNull(2_000) { wait().await() }
    }

    @SuppressLint("MissingPermission")
    private fun close(g: BluetoothGatt) {
        runCatching { g.disconnect() }
        runCatching { g.close() }
    }

    companion object {
        val IMMEDIATE_ALERT: UUID = UUID.fromString("00001802-0000-1000-8000-00805f9b34fb")
        val ALERT_LEVEL: UUID = UUID.fromString("00002a06-0000-1000-8000-00805f9b34fb")
        const val NO_ALERT: Byte = 0
        const val HIGH_ALERT: Byte = 2
    }
}
