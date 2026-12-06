package io.github.tonyispht.devicealert.core.hci

/** One advertising packet heard by the adapter, before it is merged with its scan response. */
class AdvReport(
    /** Normalized address, upper case with colons. */
    val address: String,
    /** 0 public, 1 random, 2 public identity, 3 random identity. */
    val addressType: Int,
    val data: ByteArray,
    /** Signal strength in dBm; -127 when the adapter could not tell. */
    val rssi: Int,
    val isScanResponse: Boolean,
    val connectable: Boolean,
    /** Extended reports only: 0 complete, 1 more data follows, 2 truncated. Legacy reports are always 0. */
    val dataStatus: Int = 0,
    /** Extended reports only: advertising set id, to tell fragments of different sets apart. */
    val sid: Int = 0,
)

sealed interface HciEvent {
    class CommandComplete(val opcode: Int, val returnParams: ByteArray) : HciEvent {
        /** The first return parameter is the status; 0 is success. */
        val status: Int get() = if (returnParams.isEmpty()) 0 else returnParams[0].toInt() and 0xFF
    }

    class CommandStatus(val opcode: Int, val status: Int) : HciEvent

    class AdvReports(val reports: List<AdvReport>) : HciEvent

    class Other(val code: Int) : HciEvent
}

/**
 * Cuts the byte stream from the controller into whole events. An event can arrive in pieces (it is longer than
 * the USB packet size) or several can arrive together, so bytes are kept until an event is complete.
 */
class HciEventFramer {
    private var buffer = ByteArray(1024)
    private var size = 0

    /** Adds [count] bytes of [chunk] and returns every event that is now complete (event code, length, parameters). */
    fun feed(chunk: ByteArray, count: Int = chunk.size): List<ByteArray> {
        if (count > 0) {
            ensureCapacity(size + count)
            chunk.copyInto(buffer, size, 0, count)
            size += count
        }
        val out = ArrayList<ByteArray>()
        var start = 0
        while (size - start >= 2) {
            val total = 2 + (buffer[start + 1].toInt() and 0xFF)
            if (size - start < total) break
            out.add(buffer.copyOfRange(start, start + total))
            start += total
        }
        if (start > 0) {
            buffer.copyInto(buffer, 0, start, size)
            size -= start
        }
        return out
    }

    fun reset() {
        size = 0
    }

    private fun ensureCapacity(needed: Int) {
        if (needed > buffer.size) buffer = buffer.copyOf(maxOf(needed, buffer.size * 2))
    }
}

object HciEvents {
    const val COMMAND_COMPLETE = 0x0E
    const val COMMAND_STATUS = 0x0F
    const val LE_META = 0x3E
    const val SUB_ADV_REPORT = 0x02
    const val SUB_EXT_ADV_REPORT = 0x0D

    /** Parses one whole event as cut out by [HciEventFramer]. Anything not understood becomes [HciEvent.Other]. */
    fun parse(packet: ByteArray): HciEvent {
        if (packet.size < 2) return HciEvent.Other(-1)
        val code = packet[0].toInt() and 0xFF
        val length = packet[1].toInt() and 0xFF
        val end = minOf(packet.size, 2 + length)
        val p = packet.copyOfRange(2, end)
        return when (code) {
            COMMAND_COMPLETE -> {
                if (p.size < 3) HciEvent.Other(code)
                else HciEvent.CommandComplete(u16(p, 1), p.copyOfRange(3, p.size))
            }
            COMMAND_STATUS -> {
                if (p.size < 4) HciEvent.Other(code)
                else HciEvent.CommandStatus(u16(p, 2), p[0].toInt() and 0xFF)
            }
            LE_META -> {
                if (p.isEmpty()) HciEvent.Other(code)
                else when (p[0].toInt() and 0xFF) {
                    SUB_ADV_REPORT -> HciEvent.AdvReports(parseLegacyReports(p))
                    SUB_EXT_ADV_REPORT -> HciEvent.AdvReports(parseExtendedReports(p))
                    else -> HciEvent.Other(code)
                }
            }
            else -> HciEvent.Other(code)
        }
    }

    /** LE Advertising Report: subevent, count, then per report type, address type, address, data length, data, RSSI. */
    private fun parseLegacyReports(p: ByteArray): List<AdvReport> {
        val out = ArrayList<AdvReport>()
        if (p.size < 2) return out
        val count = p[1].toInt() and 0xFF
        var i = 2
        repeat(count) {
            if (i + 9 > p.size) return out
            val eventType = p[i].toInt() and 0xFF
            val addressType = p[i + 1].toInt() and 0xFF
            val address = formatAddress(p, i + 2)
            val dataLength = p[i + 8].toInt() and 0xFF
            if (i + 9 + dataLength + 1 > p.size) return out
            val data = p.copyOfRange(i + 9, i + 9 + dataLength)
            val rssi = rssiOf(p[i + 9 + dataLength])
            out.add(
                AdvReport(
                    address = address,
                    addressType = addressType,
                    data = data,
                    rssi = rssi,
                    isScanResponse = eventType == 0x04,
                    connectable = eventType == 0x00 || eventType == 0x01,
                ),
            )
            i += 9 + dataLength + 1
        }
        return out
    }

    /**
     * LE Extended Advertising Report: subevent, count, then per report event type (2 bytes), address type, address,
     * primary and secondary PHY, set id, TX power, RSSI, periodic interval (2), direct address type and address, data length, data.
     */
    private fun parseExtendedReports(p: ByteArray): List<AdvReport> {
        val out = ArrayList<AdvReport>()
        if (p.size < 2) return out
        val count = p[1].toInt() and 0xFF
        var i = 2
        repeat(count) {
            if (i + EXT_HEADER > p.size) return out
            val eventType = u16(p, i)
            val addressType = p[i + 2].toInt() and 0xFF
            val address = formatAddress(p, i + 3)
            val sid = p[i + 11].toInt() and 0xFF
            val rssi = rssiOf(p[i + 13])
            val dataLength = p[i + 23].toInt() and 0xFF
            if (i + EXT_HEADER + dataLength > p.size) return out
            val data = p.copyOfRange(i + EXT_HEADER, i + EXT_HEADER + dataLength)
            out.add(
                AdvReport(
                    address = address,
                    addressType = addressType,
                    data = data,
                    rssi = rssi,
                    isScanResponse = (eventType and 0x08) != 0,
                    connectable = (eventType and 0x01) != 0,
                    dataStatus = (eventType shr 5) and 0x03,
                    sid = sid,
                ),
            )
            i += EXT_HEADER + dataLength
        }
        return out
    }

    /** The per-report bytes before the data in an extended report. */
    private const val EXT_HEADER = 24

    /** Addresses go over the air least significant byte first; people write them most significant byte first. */
    fun formatAddress(bytes: ByteArray, offset: Int): String =
        (5 downTo 0).joinToString(":") { "%02X".format(bytes[offset + it].toInt() and 0xFF) }

    /** 127 means the adapter had no reading. */
    private fun rssiOf(b: Byte): Int = if (b.toInt() == 127) -127 else b.toInt()

    private fun u16(b: ByteArray, offset: Int): Int =
        (b[offset].toInt() and 0xFF) or ((b[offset + 1].toInt() and 0xFF) shl 8)
}
