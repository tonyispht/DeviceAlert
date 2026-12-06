package io.github.tonyispht.devicealert.scan

import android.annotation.SuppressLint
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import io.github.tonyispht.devicealert.core.devicedb.GattValues
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.UUID

/** One live update from a connected device. */
sealed interface GattLive {
    data object Connecting : GattLive
    data class Subscribed(val count: Int) : GattLive
    data class Value(val characteristic: String, val label: String?, val text: String, val atMillis: Long) : GattLive
    data class Failed(val reason: String) : GattLive
}

/**
 * Connects to one device and listens to every characteristic that pushes updates (notify or indicate): battery, heart rate,
 * temperature and so on. Runs only while the flow is collected and disconnects when collection stops. Untested on hardware.
 */
class GattNotifier(private val context: Context) {
    @SuppressLint("MissingPermission")
    fun listen(address: String): Flow<GattLive> = callbackFlow {
        if (!ScanSupport.hasConnectPermission(context)) { trySend(GattLive.Failed("Bluetooth connect permission is not granted")); close(); return@callbackFlow }
        val adapter = ScanSupport.adapter(context)
        val device = adapter?.let { runCatching { it.getRemoteDevice(address) }.getOrNull() }
        if (device == null) { trySend(GattLive.Failed("Bluetooth is not available")); close(); return@callbackFlow }
        trySend(GattLive.Connecting)
        val queue = ArrayDeque<BluetoothGattCharacteristic>()
        fun next(gatt: BluetoothGatt) {
            val c = queue.removeFirstOrNull() ?: return
            gatt.setCharacteristicNotification(c, true)
            val d = c.getDescriptor(CCCD)
            if (d == null) { next(gatt); return }
            val indicate = c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY == 0
            val value = if (indicate) BluetoothGattDescriptor.ENABLE_INDICATION_VALUE else BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            run { d.value = value; if (!gatt.writeDescriptor(d)) next(gatt) }
        }
        fun emit(c: BluetoothGattCharacteristic, value: ByteArray) {
            val short = NearbyScanner.shortUuid(c.uuid.toString())
            trySend(GattLive.Value(short, GattValues.label(short), GattValues.describe(short, value), System.currentTimeMillis()))
        }
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) gatt.discoverServices()
                else { trySend(GattLive.Failed("Disconnected (status $status). The device may not allow connections or went out of range.")); close() }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) { trySend(GattLive.Failed("Connected, but the service list could not be read")); close(); return }
                for (s in gatt.services) for (c in s.characteristics) {
                    val p = c.properties
                    if ((p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 || p and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) && queue.size < MAX_SUBSCRIPTIONS) queue.addLast(c)
                }
                trySend(GattLive.Subscribed(queue.size))
                if (queue.isEmpty()) { trySend(GattLive.Failed("This device has nothing that sends live updates")); close(); return }
                next(gatt)
            }

            override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                next(gatt)
            }

            @Deprecated("Used on Android 12 only")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                @Suppress("DEPRECATION")
                characteristic.value?.let { emit(characteristic, it) }
            }

            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
                emit(characteristic, value)
            }
        }
        val gatt = device.connectGatt(context, false, callback, android.bluetooth.BluetoothDevice.TRANSPORT_LE)
        if (gatt == null) { trySend(GattLive.Failed("Could not start a connection")); close() }
        awaitClose {
            runCatching { gatt?.disconnect() }
            runCatching { gatt?.close() }
        }
    }

    private companion object {
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val MAX_SUBSCRIPTIONS = 8
    }
}
