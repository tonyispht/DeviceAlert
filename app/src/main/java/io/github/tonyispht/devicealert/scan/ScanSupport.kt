package io.github.tonyispht.devicealert.scan

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import io.github.tonyispht.devicealert.core.FilterSpec
import io.github.tonyispht.devicealert.core.Observation
import io.github.tonyispht.devicealert.core.ScanModeSetting
import io.github.tonyispht.devicealert.core.devicedb.FindHub

/** Small Android helpers shared by the monitoring scanner and the Scan nearby screen. */
object ScanSupport {

    fun hasScanPermission(context: Context): Boolean = granted(context, Manifest.permission.BLUETOOTH_SCAN)

    fun hasFineLocation(context: Context): Boolean = granted(context, Manifest.permission.ACCESS_FINE_LOCATION)

    fun hasConnectPermission(context: Context): Boolean = granted(context, Manifest.permission.BLUETOOTH_CONNECT)

    private fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun adapter(context: Context) =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    fun isBluetoothOn(context: Context): Boolean = adapter(context)?.isEnabled == true

    fun isLocationServicesOn(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return LocationManagerCompat.isLocationEnabled(lm)
    }

    fun toScanFilters(specs: List<FilterSpec>): List<ScanFilter> = specs.map { spec ->
        ScanFilter.Builder().apply {
            spec.name?.let { setDeviceName(it) }
            spec.address?.let { setDeviceAddress(it) }
            // Any data from this company: a one-byte pattern with an all-zero mask matches everything.
            spec.manufacturerId?.let { setManufacturerData(it, byteArrayOf(0), byteArrayOf(0)) }
            spec.serviceId?.let { setServiceUuid(parcelUuid(it)) }
            spec.serviceDataId?.let {
                setServiceData(parcelUuid(it), byteArrayOf(spec.firstByte.toByte()), byteArrayOf(spec.firstByteMask.toByte()))
            }
        }.build()
    }

    private fun parcelUuid(shortId: String): ParcelUuid = ParcelUuid.fromString("0000$shortId-0000-1000-8000-00805f9b34fb")

    fun toScanSettings(mode: ScanModeSetting): ScanSettings = ScanSettings.Builder()
        .setScanMode(
            when (mode) {
                ScanModeSetting.LOW_LATENCY -> ScanSettings.SCAN_MODE_LOW_LATENCY
                ScanModeSetting.BALANCED -> ScanSettings.SCAN_MODE_BALANCED
                ScanModeSetting.LOW_POWER -> ScanSettings.SCAN_MODE_LOW_POWER
            },
        )
        .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
        .setReportDelay(0)
        .build()

    /** Converts a scan result. The cached name needs BLUETOOTH_CONNECT; without it only the advertised name is used. */
    @SuppressLint("MissingPermission")
    fun toObservation(result: ScanResult): Observation {
        val device = result.device
        val cached = try {
            device.name
        } catch (e: SecurityException) {
            null
        }
        val record = result.scanRecord
        val mfg = HashMap<Int, String>()
        record?.manufacturerSpecificData?.let { sparse ->
            for (i in 0 until sparse.size()) {
                mfg[sparse.keyAt(i)] = sparse.valueAt(i).take(24).joinToString("") { "%02x".format(it) }
            }
        }
        val uuids = LinkedHashSet<String>()
        record?.serviceUuids?.forEach { uuids += NearbyScanner.shortUuid(it.uuid.toString()) }
        record?.serviceData?.forEach { (key, value) ->
            val id = NearbyScanner.shortUuid(key.uuid.toString())
            uuids += id
            FindHub.marker(mapOf(id to value.joinToString("") { "%02x".format(it) }))?.let { uuids += it }
        }
        return Observation(
            address = device.address,
            scanRecordName = record?.deviceName,
            cachedName = cached,
            rssi = result.rssi,
            manufacturerHex = mfg,
            serviceUuids = uuids.toList(),
        )
    }

    fun failureText(code: Int): String = when (code) {
        android.bluetooth.le.ScanCallback.SCAN_FAILED_ALREADY_STARTED -> "Scan already started (1)"
        android.bluetooth.le.ScanCallback.SCAN_FAILED_APPLICATION_REGISTRATION_FAILED -> "Scan registration failed (2)"
        android.bluetooth.le.ScanCallback.SCAN_FAILED_INTERNAL_ERROR -> "Bluetooth internal error (3)"
        android.bluetooth.le.ScanCallback.SCAN_FAILED_FEATURE_UNSUPPORTED -> "Scan feature unsupported (4)"
        android.bluetooth.le.ScanCallback.SCAN_FAILED_OUT_OF_HARDWARE_RESOURCES -> "Out of hardware filter resources (5)"
        android.bluetooth.le.ScanCallback.SCAN_FAILED_SCANNING_TOO_FREQUENTLY -> "Scanning too frequently (6)"
        else -> "Unknown scan failure ($code)"
    }
}
