package io.github.tonyispht.devicealert.scan

import io.github.tonyispht.devicealert.core.devicedb.FindHub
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
    /** Manufacturer data as hex (first 24 bytes) by Bluetooth company id, for the device database. */
    val manufacturerHex: Map<Int, String> = emptyMap(),
    /** Advertised service UUIDs: 4 hex digits for 16-bit ones, the full UUID otherwise. */
    val serviceUuids: List<String> = emptyList(),
    /** Service data by short UUID, as hex, for decoding weather sensors and beacons. */
    val serviceDataHex: Map<String, String> = emptyMap(),
    val txPower: Int? = null,
    val flags: Int? = null,
    /** The whole advertisement as hex (up to 62 bytes), for the Raw data view. */
    val rawHex: String? = null,
    /** Whether the device accepts connections (from the scan result). */
    val connectable: Boolean = true,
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
    private var externalJob: Job? = null
    private var externalStateJob: Job? = null

    private fun externalAdapter(): ExternalAdapter? =
        (context.applicationContext as? io.github.tonyispht.devicealert.DeviceAlertApp)?.container?.externalAdapter

    private fun container() = (context.applicationContext as? io.github.tonyispht.devicealert.DeviceAlertApp)?.container

    private fun logSignal(address: String, rssi: Int, source: String, rawHex: String?, tx: Int?) {
        val c = container() ?: return
        val now = clock.nowMillis()
        c.signalLog.record(address, rssi, now, source, rawHex, tx)
        c.signalLog.smooth(address)?.let { c.trendBook.update(address, it, now, true) }
    }

    private fun externalScanning(): Boolean = externalAdapter()?.state?.value?.status == ExternalAdapterStatus.SCANNING

    /** Also listens to the USB adapter, if the Settings switch is on and one is plugged in. */
    private fun startExternal() {
        if (externalJob != null) return
        val adapter = externalAdapter() ?: return
        adapter.acquire(ExternalAdapter.OWNER_NEARBY)
        externalJob = scope.launch { adapter.packets.collect { ingest(it) } }
        externalStateJob = scope.launch {
            adapter.state.collect { st ->
                if (callback != null) return@collect
                if (st.status == ExternalAdapterStatus.SCANNING) {
                    _status.value = NearbyStatus.SCANNING
                    startPruning()
                } else if (_status.value == NearbyStatus.SCANNING) {
                    _status.value = NearbyStatus.IDLE
                }
            }
        }
    }

    private fun stopExternal() {
        externalJob?.cancel()
        externalStateJob?.cancel()
        externalJob = null
        externalStateJob = null
        externalAdapter()?.release(ExternalAdapter.OWNER_NEARBY)
    }

    private fun startPruning() {
        if (pruneJob != null) return
        pruneJob = scope.launch {
            while (isActive) {
                delay(PRUNE_PERIOD_MILLIS)
                val cutoff = clock.nowMillis() - STALE_AFTER_MILLIS
                found.entries.removeAll { it.value.lastSeenMillis < cutoff }
                publish()
            }
        }
    }

    /** Adds what the USB adapter heard; merges with what the phone's own scanner heard from the same address. */
    private fun ingest(p: io.github.tonyispht.devicealert.core.hci.AdvertPacket) {
        val previous = found[p.address]
        val mfg = HashMap<Int, String>(previous?.manufacturerHex.orEmpty())
        mfg.putAll(p.manufacturerHex)
        val uuids = LinkedHashSet<String>(previous?.serviceUuids.orEmpty())
        uuids.addAll(p.serviceUuids)
        val svcData = HashMap<String, String>(previous?.serviceDataHex.orEmpty())
        svcData.putAll(p.serviceDataHex)
        FindHub.marker(svcData)?.let { uuids += it }
        val now = clock.nowMillis()
        logSignal(p.address, p.rssi, io.github.tonyispht.devicealert.core.signal.SignalSource.USB, p.rawHex, p.txPower)
        found[p.address] = NearbyDevice(
            address = p.address,
            name = p.name ?: previous?.name,
            rssi = p.rssi,
            lastSeenMillis = now,
            firstSeenMillis = previous?.firstSeenMillis ?: now,
            manufacturerHex = mfg,
            serviceUuids = uuids.toList(),
            serviceDataHex = svcData,
            txPower = p.txPower ?: previous?.txPower,
            flags = p.flags ?: previous?.flags,
            rawHex = p.rawHex ?: previous?.rawHex,
            connectable = p.connectable || previous?.connectable == true,
        )
        publish()
    }

    @SuppressLint("MissingPermission")
    fun start() {
        startExternal()
        if (callback != null) return
        val blocker = when {
            !ScanSupport.hasScanPermission(context) || !ScanSupport.hasFineLocation(context) -> NearbyStatus.PERMISSION_MISSING
            !ScanSupport.isBluetoothOn(context) -> NearbyStatus.BLUETOOTH_OFF
            !ScanSupport.isLocationServicesOn(context) -> NearbyStatus.LOCATION_OFF
            else -> null
        }
        if (blocker != null) {
            _status.value = if (externalScanning()) NearbyStatus.SCANNING else blocker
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
                val previous = found[address]
                val record = result.scanRecord
                val mfg = HashMap<Int, String>(previous?.manufacturerHex.orEmpty())
                record?.manufacturerSpecificData?.let { sparse ->
                    for (i in 0 until sparse.size()) {
                        mfg[sparse.keyAt(i)] = sparse.valueAt(i).take(40).joinToString("") { "%02x".format(it) }
                    }
                }
                val uuids = LinkedHashSet<String>(previous?.serviceUuids.orEmpty())
                record?.serviceUuids?.forEach { uuids += shortUuid(it.uuid.toString()) }
                record?.serviceData?.keys?.forEach { uuids += shortUuid(it.uuid.toString()) }
                val svcData = HashMap<String, String>(previous?.serviceDataHex.orEmpty())
                record?.serviceData?.forEach { (k, v) -> svcData[shortUuid(k.uuid.toString())] = v.joinToString("") { "%02x".format(it) } }
                FindHub.marker(svcData)?.let { uuids += it }
                logSignal(address, obs.rssi, io.github.tonyispht.devicealert.core.signal.SignalSource.PHONE, record?.bytes?.joinToString("") { "%02x".format(it) }, record?.txPowerLevel?.takeIf { it != Int.MIN_VALUE })
                found[address] = NearbyDevice(
                    address = address,
                    name = obs.scanRecordName ?: obs.cachedName,
                    rssi = obs.rssi,
                    lastSeenMillis = clock.nowMillis(),
                    firstSeenMillis = previous?.firstSeenMillis ?: clock.nowMillis(),
                    manufacturerHex = mfg,
                    serviceUuids = uuids.toList(),
                    serviceDataHex = svcData,
                    txPower = record?.txPowerLevel?.takeIf { it != Int.MIN_VALUE } ?: previous?.txPower,
                    flags = record?.advertiseFlags?.takeIf { it >= 0 } ?: previous?.flags,
                    rawHex = record?.bytes?.joinToString("") { "%02x".format(it) } ?: previous?.rawHex,
                    connectable = result.isConnectable || previous?.connectable == true,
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
        startPruning()
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        stopExternal()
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

    companion object {
        private const val BASE_UUID_SUFFIX = "-0000-1000-8000-00805f9b34fb"

        /** 16-bit UUIDs shown as 4 hex digits, everything else as the full lower-case UUID. */
        fun shortUuid(uuid: String): String {
            val u = uuid.lowercase()
            return if (u.startsWith("0000") && u.endsWith(BASE_UUID_SUFFIX)) u.substring(4, 8) else u
        }

        private const val PRUNE_PERIOD_MILLIS = 5_000L
        private const val STALE_AFTER_MILLIS = 30_000L
    }
}
