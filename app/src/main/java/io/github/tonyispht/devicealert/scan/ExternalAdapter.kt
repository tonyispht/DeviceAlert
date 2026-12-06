package io.github.tonyispht.devicealert.scan

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import io.github.tonyispht.devicealert.core.AppSettings
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.core.hci.AdvertMerger
import io.github.tonyispht.devicealert.core.hci.AdvertPacket
import io.github.tonyispht.devicealert.core.hci.FirmwareSource
import io.github.tonyispht.devicealert.core.hci.HciScanConfig
import io.github.tonyispht.devicealert.core.hci.HciScanSession
import io.github.tonyispht.devicealert.core.hci.HciTransport
import io.github.tonyispht.devicealert.core.hci.SessionStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

enum class ExternalAdapterStatus { OFF, NO_ADAPTER, NEEDS_PERMISSION, STARTING, SCANNING, ERROR }

data class ExternalAdapterState(
    val status: ExternalAdapterStatus = ExternalAdapterStatus.OFF,
    /** Maker, product and USB ids of the adapter, when one is plugged in. */
    val deviceLabel: String? = null,
    /** What the adapter says it is, for example "Bluetooth 5.0, Realtek". */
    val controller: String? = null,
    /** "extended" or "legacy" scanning. */
    val mode: String? = null,
    /** The adapter's raw version numbers and whether the app sent it firmware, for finding out why nothing is heard. */
    val technical: String? = null,
    /** HCI events the adapter has sent, and advertising reports inside them. Events without reports mean it is alive but hears nothing. */
    val events: Long = 0,
    val reports: Long = 0,
    /** The reason for ERROR, or a hint. */
    val detail: String? = null,
    val packets: Long = 0,
    val lastPacketWallMillis: Long = 0,
)

/** Reads advertisements through a USB Bluetooth adapter instead of (or as well as) the phone's own Bluetooth. */
class UsbHciTransport(
    private val connection: UsbDeviceConnection,
    private val iface: UsbInterface,
    private val events: UsbEndpoint,
) : HciTransport {
    private val buffer = ByteArray(maxOf(events.maxPacketSize, 16))
    private var quickFailures = 0

    /** HCI commands travel in a class-specific control request to the device. */
    override fun sendCommand(packet: ByteArray): Boolean =
        connection.controlTransfer(REQUEST_TYPE_CLASS, 0, 0, 0, packet, packet.size, COMMAND_TIMEOUT_MILLIS) == packet.size

    override fun read(timeoutMillis: Int): ByteArray? {
        val started = SystemClock.elapsedRealtime()
        val n = connection.bulkTransfer(events, buffer, buffer.size, timeoutMillis)
        if (n > 0) {
            quickFailures = 0
            return buffer.copyOf(n)
        }
        // A timeout is normal when nothing is nearby. Failing at once, over and over, means the device is gone.
        if (SystemClock.elapsedRealtime() - started < timeoutMillis / 2) {
            quickFailures++
            if (quickFailures > MAX_QUICK_FAILURES) throw IOException("USB read keeps failing")
            SystemClock.sleep(10)
        } else {
            quickFailures = 0
        }
        return null
    }

    fun close() {
        runCatching { connection.releaseInterface(iface) }
        runCatching { connection.close() }
    }

    companion object {
        private const val REQUEST_TYPE_CLASS = 0x20
        private const val COMMAND_TIMEOUT_MILLIS = 2_000
        private const val MAX_QUICK_FAILURES = 50

        class Opened(val transport: UsbHciTransport?, val error: String?)

        /** Opens the adapter's Bluetooth interface and finds the endpoint that delivers events. */
        fun open(manager: UsbManager, device: UsbDevice): Opened {
            var chosen: UsbInterface? = null
            for (i in 0 until device.interfaceCount) {
                val f = device.getInterface(i)
                if (isBluetooth(f.interfaceClass, f.interfaceSubclass, f.interfaceProtocol) && f.alternateSetting == 0) {
                    chosen = f
                    break
                }
            }
            val iface = chosen ?: return Opened(null, "The adapter has no Bluetooth interface.")
            var eventEndpoint: UsbEndpoint? = null
            for (j in 0 until iface.endpointCount) {
                val e = iface.getEndpoint(j)
                if (e.type == UsbConstants.USB_ENDPOINT_XFER_INT && e.direction == UsbConstants.USB_DIR_IN) {
                    eventEndpoint = e
                    break
                }
            }
            val endpoint = eventEndpoint ?: return Opened(null, "The adapter has no event endpoint.")
            val connection = manager.openDevice(device) ?: return Opened(null, "Android would not open the adapter.")
            if (!connection.claimInterface(iface, true)) {
                connection.close()
                return Opened(null, "Another driver holds the adapter; it could not be claimed.")
            }
            return Opened(UsbHciTransport(connection, iface, endpoint), null)
        }

        fun isBluetooth(cls: Int, subclass: Int, protocol: Int) = cls == 0xE0 && subclass == 0x01 && protocol == 0x01

        fun isBluetoothController(device: UsbDevice): Boolean {
            if (isBluetooth(device.deviceClass, device.deviceSubclass, device.deviceProtocol)) return true
            for (i in 0 until device.interfaceCount) {
                val f = device.getInterface(i)
                if (isBluetooth(f.interfaceClass, f.interfaceSubclass, f.interfaceProtocol)) return true
            }
            return false
        }
    }
}

/**
 * Finds a USB Bluetooth adapter, asks for permission, runs an HCI scan on it and publishes what it hears as [packets].
 * Used by the monitoring service and the Scan nearby screen; each calls [acquire] while it needs the adapter and
 * [release] when it is done. Nothing runs without an owner, and nothing runs unless the Settings switch is on.
 */
class ExternalAdapter(
    context: Context,
    private val scope: CoroutineScope,
    private val settings: Flow<AppSettings>,
    private val log: (String) -> Unit,
) {
    private val app = context.applicationContext
    private val usb = app.getSystemService(Context.USB_SERVICE) as? UsbManager

    private val _packets = MutableSharedFlow<AdvertPacket>(extraBufferCapacity = 512, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val packets: SharedFlow<AdvertPacket> = _packets

    private val _state = MutableStateFlow(ExternalAdapterState())
    val state: StateFlow<ExternalAdapterState> = _state.asStateFlow()

    private val lock = Any()
    private val owners = LinkedHashSet<String>()
    private var job: Job? = null
    private var finishing: Job? = null
    private var receiverRegistered = false
    private var requestedFor: String? = null

    @Volatile
    private var current = AppSettings()

    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var wakeLock: PowerManager.WakeLock? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            wake.trySend(Unit)
        }
    }

    fun acquire(owner: String) {
        synchronized(lock) {
            owners.add(owner)
            if (job != null) return
            registerReceiver()
            val previous = finishing
            job = scope.launch {
                previous?.join()
                manage()
            }
        }
    }

    fun release(owner: String) {
        synchronized(lock) {
            owners.remove(owner)
            if (owners.isNotEmpty()) return
            job?.cancel()
            finishing = job
            job = null
            unregisterReceiver()
        }
        _state.value = ExternalAdapterState()
    }

    /** Shows the Android permission dialog for the adapter, if one is plugged in. Call while the app is on screen. */
    fun requestPermission() {
        val manager = usb ?: return
        val device = manager.deviceList.values.firstOrNull { UsbHciTransport.isBluetoothController(it) } ?: return
        if (!manager.hasPermission(device)) askPermission(manager, device)
        wake.trySend(Unit)
    }

    /** Looks for the adapter again now instead of waiting for the next check. */
    fun refresh() {
        requestedFor = null
        wake.trySend(Unit)
    }

    private fun askPermission(manager: UsbManager, device: UsbDevice) {
        val intent = Intent(ACTION_PERMISSION).setPackage(app.packageName)
        val pending = PendingIntent.getBroadcast(app, 0, intent, PendingIntent.FLAG_MUTABLE)
        runCatching { manager.requestPermission(device, pending) }
    }

    private fun registerReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(ACTION_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
    }

    private fun unregisterReceiver() {
        if (!receiverRegistered) return
        runCatching { app.unregisterReceiver(receiver) }
        receiverRegistered = false
    }

    private fun set(status: ExternalAdapterStatus, label: String? = null, detail: String? = null) {
        val before = _state.value
        _state.update {
            it.copy(
                status = status,
                deviceLabel = label,
                detail = detail,
                controller = if (status == ExternalAdapterStatus.SCANNING) it.controller else null,
                mode = if (status == ExternalAdapterStatus.SCANNING) it.mode else null,
                technical = if (status == ExternalAdapterStatus.SCANNING) it.technical else null,
            )
        }
        if (before.status != status) log("external adapter: $status" + (detail?.let { " ($it)" } ?: ""))
    }

    private suspend fun waitWake(millis: Long) {
        withTimeoutOrNull(millis) { wake.receive() }
    }

    private suspend fun manage() = coroutineScope {
        launch {
            settings.collect {
                current = it
                wake.trySend(Unit)
            }
        }
        var retryMillis = RETRY_MIN_MILLIS
        while (isActive) {
            val s = current
            val manager = usb
            if (!s.externalAdapter) {
                set(ExternalAdapterStatus.OFF)
                waitWake(5_000)
                continue
            }
            if (manager == null) {
                set(ExternalAdapterStatus.NO_ADAPTER, detail = "This phone has no USB host support.")
                waitWake(30_000)
                continue
            }
            val device = manager.deviceList.values.firstOrNull { UsbHciTransport.isBluetoothController(it) }
            if (device == null) {
                requestedFor = null
                set(ExternalAdapterStatus.NO_ADAPTER, detail = "No USB Bluetooth adapter is plugged in.")
                waitWake(3_000)
                continue
            }
            val label = describe(device)
            if (!manager.hasPermission(device)) {
                set(ExternalAdapterStatus.NEEDS_PERMISSION, label, "Android has not allowed this app to use the adapter.")
                if (requestedFor != device.deviceName) {
                    requestedFor = device.deviceName
                    askPermission(manager, device)
                }
                waitWake(3_000)
                continue
            }
            val ok = runSession(manager, device, label, s)
            retryMillis = if (ok) RETRY_MIN_MILLIS else minOf(retryMillis * 2, RETRY_MAX_MILLIS)
            waitWake(retryMillis)
        }
    }

    /** Runs one scan session until it ends. Returns true if it scanned normally and ended because of a change. */
    private suspend fun runSession(manager: UsbManager, device: UsbDevice, label: String, s: AppSettings): Boolean =
        withContext(Dispatchers.IO) {
            set(ExternalAdapterStatus.STARTING, label)
            val opened = UsbHciTransport.open(manager, device)
            val transport = opened.transport
            if (transport == null) {
                set(ExternalAdapterStatus.ERROR, label, opened.error)
                return@withContext false
            }
            val merger = AdvertMerger()
            var count = 0L
            var lastPublish = 0L
            val firmware = FirmwareSource { path ->
                runCatching { app.assets.open(path).use { it.readBytes() } }.getOrNull()
            }
            val session = HciScanSession(transport, MonotonicClock, firmware) { report ->
                val packet = merger.onReport(report, MonotonicClock.nowMillis())
                if (packet != null) {
                    _packets.tryEmit(packet)
                    count++
                }
            }
            var scanning = false
            try {
                val started = session.start(HciScanConfig.forMode(s.scanMode)) { !isActive || !current.externalAdapter }
                when (started) {
                    is SessionStart.Failed -> {
                        set(ExternalAdapterStatus.ERROR, label, started.reason)
                        return@withContext false
                    }
                    is SessionStart.Ready -> {
                        scanning = true
                        set(ExternalAdapterStatus.SCANNING, label)
                        _state.update {
                            it.copy(
                                controller = started.info.describe(),
                                technical = started.info.technical(),
                                mode = if (started.extended) "extended" else "legacy",
                                packets = 0,
                                events = 0,
                                reports = 0,
                            )
                        }
                    }
                }
                var lastCheck = SystemClock.elapsedRealtime()
                while (isActive) {
                    val cur = current
                    if (!cur.externalAdapter || cur.scanMode != s.scanMode) break
                    session.poll(POLL_MILLIS)
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastCheck >= CHECK_MILLIS) {
                        lastCheck = now
                        if (!manager.deviceList.containsKey(device.deviceName)) {
                            set(ExternalAdapterStatus.NO_ADAPTER, detail = "The adapter was unplugged.")
                            return@withContext true
                        }
                        keepAwake(cur.externalAdapterWakeLock && synchronized(lock) { owners.contains(OWNER_SERVICE) })
                    }
                    if (now - lastPublish >= PUBLISH_MILLIS) {
                        lastPublish = now
                        _state.update {
                            it.copy(
                                packets = count,
                                events = session.eventCount,
                                reports = session.reportCount,
                                lastPacketWallMillis = if (count > it.packets) System.currentTimeMillis() else it.lastPacketWallMillis,
                            )
                        }
                    }
                }
                true
            } catch (e: IOException) {
                set(ExternalAdapterStatus.ERROR, label, "USB link lost: ${e.message}")
                false
            } finally {
                keepAwake(false)
                if (scanning) session.stop()
                transport.close()
            }
        }

    /** Without this the phone can doze and the USB reads stop; with it the adapter keeps scanning with the screen off. */
    private fun keepAwake(want: Boolean) {
        if (!want) {
            wakeLock?.let { if (it.isHeld) runCatching { it.release() } }
            return
        }
        val lock = wakeLock ?: app.getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DeviceAlert:ExternalAdapter")
            ?.also { it.setReferenceCounted(false); wakeLock = it }
        // A timeout so a crash cannot leave it held; the loop renews it.
        lock?.acquire(WAKE_LOCK_MILLIS)
    }

    private fun describe(device: UsbDevice): String {
        val names = runCatching { listOfNotNull(device.manufacturerName, device.productName).joinToString(" ") }.getOrDefault("")
        val ids = "%04X:%04X".format(device.vendorId, device.productId)
        return if (names.isBlank()) ids else "$names ($ids)"
    }

    companion object {
        const val OWNER_SERVICE = "service"
        const val OWNER_NEARBY = "nearby"
        const val OWNER_SETTINGS = "settings"
        private const val ACTION_PERMISSION = "io.github.tonyispht.devicealert.action.USB_PERMISSION"
        private const val POLL_MILLIS = 500
        private const val CHECK_MILLIS = 2_000L
        private const val PUBLISH_MILLIS = 1_000L
        private const val WAKE_LOCK_MILLIS = 10 * 60_000L
        private const val RETRY_MIN_MILLIS = 3_000L
        private const val RETRY_MAX_MILLIS = 60_000L
    }
}
