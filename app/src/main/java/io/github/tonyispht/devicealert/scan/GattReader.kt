package io.github.tonyispht.devicealert.scan

import android.annotation.SuppressLint
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothProfile
import android.content.Context
import io.github.tonyispht.devicealert.core.devicedb.GattValues
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** One value read from a connected device. [value] is already readable text, or the reason it could not be read. */
data class GattItem(val service: String, val characteristic: String, val label: String?, val value: String)

/** What a quick connection reads: the device's own name and its model number. */
data class GattIdentity(val name: String?, val model: String?)

sealed interface GattResult {
    data class Success(val items: List<GattItem>, val services: List<String>) : GattResult
    data class Failure(val reason: String) : GattResult
}

/**
 * Connects to one device, lists its services and reads the characteristics that allow reading (device information,
 * battery, environmental sensing and so on). Only runs when the user asks. Disconnects when done. Untested on hardware.
 */
class GattReader(private val context: Context) {

    /** Reads only the Device Name (0x2A00) with short timeouts. Null if it cannot connect or the device has no name. */
    suspend fun readDeviceName(address: String): String? =
        (read(address, nameOnly = true) as? GattResult.Success)?.items?.firstOrNull { it.characteristic == "2a00" }?.value
            ?.takeIf { !it.startsWith("(") }

    /** Reads the Device Name and Model Number only, with short timeouts. Null when it could not connect at all. */
    suspend fun readIdentity(address: String): GattIdentity? {
        val r = read(address, nameOnly = true) as? GattResult.Success ?: return null
        fun v(c: String) = r.items.firstOrNull { it.characteristic == c }?.value?.takeIf { !it.startsWith("(") }
        return GattIdentity(v("2a00"), v("2a24"))
    }

    @SuppressLint("MissingPermission")
    suspend fun read(address: String, nameOnly: Boolean = false): GattResult {
        if (!ScanSupport.hasConnectPermission(context)) return GattResult.Failure("Bluetooth connect permission is not granted")
        val adapter = ScanSupport.adapter(context) ?: return GattResult.Failure("Bluetooth is not available")
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull()
            ?: return GattResult.Failure("Not a valid address")

        val connected = CompletableDeferred<Boolean>()
        val discovered = CompletableDeferred<Boolean>()
        var pendingRead = CompletableDeferred<Pair<Int, ByteArray?>>()

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    connected.complete(true)
                    gatt.discoverServices()
                } else {
                    connected.complete(false)
                    discovered.complete(false)
                    pendingRead.complete(status to null)
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                discovered.complete(status == BluetoothGatt.GATT_SUCCESS)
            }

            @Deprecated("Used on Android 12 only")
            override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                @Suppress("DEPRECATION")
                pendingRead.complete(status to characteristic.value)
            }

            override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                pendingRead.complete(status to value)
            }
        }

        val gatt = device.connectGatt(context, false, callback, android.bluetooth.BluetoothDevice.TRANSPORT_LE)
            ?: return GattResult.Failure("Could not start a connection")
        try {
            if (withTimeoutOrNull(if (nameOnly) 7_000 else 15_000) { connected.await() } != true) {
                return GattResult.Failure("Could not connect. The device may not allow connections, may be connected to another phone, or is out of range.")
            }
            if (withTimeoutOrNull(if (nameOnly) 7_000 else 15_000) { discovered.await() } != true) return GattResult.Failure("Connected, but the service list could not be read")

            val items = ArrayList<GattItem>()
            val serviceNames = ArrayList<String>()
            var reads = 0
            for (service in gatt.services) {
                val sName = shortName(service.uuid.toString())
                serviceNames += sName + (GattNames.service(sName)?.let { " ($it)" } ?: "")
                for (c in service.characteristics) {
                    if (c.properties and BluetoothGattCharacteristic.PROPERTY_READ == 0 || reads >= 40) continue
                    if (nameOnly && shortName(c.uuid.toString()).let { it != "2a00" && it != "2a24" }) continue
                    reads++
                    pendingRead = CompletableDeferred()
                    if (!gatt.readCharacteristic(c)) {
                        items += GattItem(sName, shortName(c.uuid.toString()), null, "(could not start read)")
                        continue
                    }
                    val result = withTimeoutOrNull(5_000) { pendingRead.await() }
                    val cName = shortName(c.uuid.toString())
                    val text = when {
                        result == null -> "(no answer)"
                        result.second == null || result.first != BluetoothGatt.GATT_SUCCESS ->
                            if (result.first == 5 || result.first == 15) "(needs pairing)" else "(read failed: ${result.first})"
                        else -> GattValues.describe(cName, result.second!!)
                    }
                    items += GattItem(sName, cName, GattValues.label(cName), text)
                }
            }
            return GattResult.Success(items, serviceNames)
        } finally {
            runCatching { gatt.disconnect() }
            runCatching { gatt.close() }
        }
    }

    private fun shortName(uuid: String) = NearbyScanner.shortUuid(uuid)
}

/** Names for common services, only used for display. */
object GattNames {
    private val services = mapOf(
        "1800" to "Generic Access", "1801" to "Generic Attribute", "180a" to "Device Information", "180f" to "Battery",
        "181a" to "Environmental Sensing", "180d" to "Heart Rate", "1809" to "Health Thermometer", "181b" to "Body Composition",
        "1816" to "Cycling Speed and Cadence", "1818" to "Cycling Power", "1814" to "Running Speed and Cadence", "1812" to "Human Interface Device",
    )

    fun service(short: String): String? = services[short.lowercase()]
}
