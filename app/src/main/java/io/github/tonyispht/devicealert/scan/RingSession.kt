package io.github.tonyispht.devicealert.scan

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import io.github.tonyispht.devicealert.core.safety.DultProtocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

sealed interface RingResult {
    data object Ringing : RingResult
    data class Unsupported(val reason: String) : RingResult
    data class Failed(val reason: String) : RingResult
}

/**
 * Makes a device beep, using the first of these it offers: the unwanted-tracker "play sound" command (DULT draft), the
 * AirTag sound characteristic (published by the AirGuard research project, not documented by Apple), or the standard
 * Immediate Alert service (0x1802). Tracker commands usually work only while the tag is away from its owner. The
 * connection stays open while ringing and [stop] ends it. Untested on hardware.
 */
class RingSession(private val context: Context) {
    private enum class Method { DULT, AIRTAG, IMMEDIATE }

    private var gatt: BluetoothGatt? = null
    private var target: BluetoothGattCharacteristic? = null
    private var method = Method.IMMEDIATE

    @Volatile private var written: CompletableDeferred<Int>? = null
    @Volatile private var described: CompletableDeferred<Int>? = null
    @Volatile private var answered: CompletableDeferred<Int>? = null

    val isRinging: Boolean get() = gatt != null && target != null

    @SuppressLint("MissingPermission")
    suspend fun start(address: String): RingResult {
        if (isRinging) return RingResult.Ringing
        if (!ScanSupport.hasConnectPermission(context)) return RingResult.Failed("Bluetooth connect permission is not granted")
        val adapter = ScanSupport.adapter(context) ?: return RingResult.Failed("Bluetooth is not available")
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return RingResult.Failed("Not a valid address")

        val connected = CompletableDeferred<Boolean>()
        val discovered = CompletableDeferred<Boolean>()
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    connected.complete(true)
                    g.discoverServices()
                } else {
                    connected.complete(false)
                    discovered.complete(false)
                    written?.complete(status)
                    described?.complete(status)
                    if (gatt === g) {
                        gatt = null
                        target = null
                    }
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                discovered.complete(status == BluetoothGatt.GATT_SUCCESS)
            }

            override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                written?.complete(status)
            }

            override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                described?.complete(status)
            }

            override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
                DultProtocol.responseStatus(value, DultProtocol.SOUND_START)?.let { answered?.complete(it) }
            }

            @Deprecated("Called below Android 13")
            override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                @Suppress("DEPRECATION")
                val value = characteristic.value ?: return
                DultProtocol.responseStatus(value, DultProtocol.SOUND_START)?.let { answered?.complete(it) }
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
        val dult = g.getService(UUID.fromString(DultProtocol.SERVICE))?.getCharacteristic(UUID.fromString(DultProtocol.CHARACTERISTIC))
        val airTag = g.getService(AIRTAG_SERVICE)?.getCharacteristic(AIRTAG_SOUND)
        val immediate = g.getService(IMMEDIATE_ALERT)?.getCharacteristic(ALERT_LEVEL)
        val c = dult ?: airTag ?: immediate
        if (c == null) {
            close(g)
            return RingResult.Unsupported("This device offers no sound command the app knows, so it cannot be made to ring from here. Tile and many headphones only ring from their own apps.")
        }
        method = if (dult != null) Method.DULT else if (airTag != null) Method.AIRTAG else Method.IMMEDIATE
        gatt = g
        target = c

        val failure = when (method) {
            Method.DULT -> startDult(g, c)
            Method.AIRTAG -> check(write(g, c, byteArrayOf(AIRTAG_PLAY), BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT))
            Method.IMMEDIATE -> check(write(g, c, byteArrayOf(HIGH_ALERT), BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE))
        }
        return if (failure == null) RingResult.Ringing else {
            gatt = null
            target = null
            close(g)
            RingResult.Failed(failure)
        }
    }

    /** Null when the write went through; silence counts as sent, as write-without-response may not report back. */
    private fun check(status: Int?): String? = when (status) {
        null, BluetoothGatt.GATT_SUCCESS -> null
        5, 15 -> "The device needs pairing before it will ring"
        else -> "The device refused the ring request (code $status)"
    }

    /** The tag answers with an indication, so those are switched on first. */
    @SuppressLint("MissingPermission")
    private suspend fun startDult(g: BluetoothGatt, c: BluetoothGattCharacteristic): String? {
        val answer = CompletableDeferred<Int>()
        answered = answer
        if (g.setCharacteristicNotification(c, true)) {
            c.getDescriptor(CLIENT_CONFIG)?.let { enableIndications(g, it) }
        }
        check(write(g, c, DultProtocol.command(DultProtocol.SOUND_START), BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT))?.let { return it }
        val status = withTimeoutOrNull(4_000) { answer.await() }
        return if (status == null || status == DultProtocol.STATUS_SUCCESS) null
        else "The tag would not play a sound. Tags only allow this while they are away from their owner."
    }

    @SuppressLint("MissingPermission")
    private suspend fun enableIndications(g: BluetoothGatt, d: BluetoothGattDescriptor) {
        val done = CompletableDeferred<Int>()
        described = done
        val value = BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
        val started = if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(d, value) == android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                d.value = value
                g.writeDescriptor(d)
            }
        }
        if (started) withTimeoutOrNull(3_000) { done.await() }
    }

    /** Stops the sound where the device has a command for it, and disconnects. Safe to call when nothing is ringing. */
    suspend fun stop() {
        val g = gatt ?: return
        val c = target
        if (c != null) {
            when (method) {
                Method.DULT -> write(g, c, DultProtocol.command(DultProtocol.SOUND_STOP), BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
                Method.IMMEDIATE -> write(g, c, byteArrayOf(NO_ALERT), BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
                Method.AIRTAG -> Unit // it stops by itself
            }
        }
        gatt = null
        target = null
        close(g)
    }

    @SuppressLint("MissingPermission")
    private suspend fun write(g: BluetoothGatt, c: BluetoothGattCharacteristic, bytes: ByteArray, type: Int): Int? {
        val done = CompletableDeferred<Int>()
        written = done
        val started = if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(c, bytes, type) == android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                c.writeType = type
                c.value = bytes
                g.writeCharacteristic(c)
            }
        }
        if (!started) return -1
        return withTimeoutOrNull(3_000) { done.await() }
    }

    @SuppressLint("MissingPermission")
    private fun close(g: BluetoothGatt) {
        runCatching { g.disconnect() }
        runCatching { g.close() }
    }

    companion object {
        val IMMEDIATE_ALERT: UUID = UUID.fromString("00001802-0000-1000-8000-00805f9b34fb")
        val ALERT_LEVEL: UUID = UUID.fromString("00002a06-0000-1000-8000-00805f9b34fb")
        val AIRTAG_SERVICE: UUID = UUID.fromString("7dfc9000-7d1c-4951-86aa-8d9728f8d66c")
        val AIRTAG_SOUND: UUID = UUID.fromString("7dfc9001-7d1c-4951-86aa-8d9728f8d66c")
        private val CLIENT_CONFIG: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val AIRTAG_PLAY: Byte = 0xAF.toByte()
        const val NO_ALERT: Byte = 0
        const val HIGH_ALERT: Byte = 2
    }
}
