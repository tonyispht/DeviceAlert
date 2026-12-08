package io.github.tonyispht.devicealert.core.hci

import io.github.tonyispht.devicealert.core.devicedb.FindHub
import io.github.tonyispht.devicealert.core.Observation

/**
 * What an external adapter heard from one device, advertisement and scan response merged. Same fields the phone's own
 * scanner gives the app, so the rest of the app treats both alike.
 */
class AdvertPacket(
    val address: String,
    val addressType: Int,
    val name: String?,
    val rssi: Int,
    /** Manufacturer data as hex by company id (the bytes after the id, up to 40). */
    val manufacturerHex: Map<Int, String>,
    /** 4 hex digits for 16-bit UUIDs, the full lower-case UUID otherwise. */
    val serviceUuids: List<String>,
    val serviceDataHex: Map<String, String>,
    val txPower: Int?,
    val flags: Int?,
    /** The raw advertisement as hex (up to 62 bytes). */
    val rawHex: String?,
    val connectable: Boolean,
) {
    fun toObservation(): Observation = Observation(
        address = address,
        scanRecordName = name,
        cachedName = null,
        rssi = rssi,
        manufacturerHex = manufacturerHex.mapValues { it.value.take(OBSERVATION_HEX_CHARS) },
        serviceUuids = serviceUuids + listOfNotNull(FindHub.marker(serviceDataHex)),
    )

    private companion object {
        const val OBSERVATION_HEX_CHARS = 48
    }
}

/** Reads the length-type-value structures inside advertisement data. */
object AdvParser {

    class Parsed(
        val name: String?,
        val flags: Int?,
        val txPower: Int?,
        val manufacturerHex: Map<Int, String>,
        val serviceUuids: List<String>,
        val serviceDataHex: Map<String, String>,
    ) {
        /** Changes whenever something worth passing on changes (not the signal strength). */
        fun signature(): Int {
            var h = name.hashCode()
            h = 31 * h + manufacturerHex.hashCode()
            h = 31 * h + serviceUuids.hashCode()
            h = 31 * h + serviceDataHex.hashCode()
            return h
        }
    }

    private const val BASE_UUID_SUFFIX = "-0000-1000-8000-00805f9b34fb"

    fun parse(data: ByteArray): Parsed {
        var completeName: String? = null
        var shortName: String? = null
        var flags: Int? = null
        var txPower: Int? = null
        val mfg = LinkedHashMap<Int, String>()
        val uuids = LinkedHashSet<String>()
        val serviceData = LinkedHashMap<String, String>()

        var i = 0
        while (i < data.size) {
            val len = data[i].toInt() and 0xFF
            if (len == 0) break // padding
            if (i + 1 + len > data.size) break // cut off; keep what was read
            val type = data[i + 1].toInt() and 0xFF
            val start = i + 2
            val end = i + 1 + len // exclusive
            when (type) {
                0x01 -> if (end > start) flags = data[start].toInt() and 0xFF
                0x08 -> shortName = text(data, start, end)
                0x09 -> completeName = text(data, start, end)
                0x0A -> if (end > start) txPower = data[start].toInt()
                0x02, 0x03 -> uuidList(data, start, end, 2).forEach { uuids.add(it) }
                0x04, 0x05 -> uuidList(data, start, end, 4).forEach { uuids.add(it) }
                0x06, 0x07 -> uuidList(data, start, end, 16).forEach { uuids.add(it) }
                0x16 -> if (end - start >= 2) {
                    val id = uuidAt(data, start, 2)
                    uuids.add(id)
                    serviceData[id] = hex(data, start + 2, end)
                }
                0x20 -> if (end - start >= 4) {
                    val id = uuidAt(data, start, 4)
                    uuids.add(id)
                    serviceData[id] = hex(data, start + 4, end)
                }
                0x21 -> if (end - start >= 16) {
                    val id = uuidAt(data, start, 16)
                    uuids.add(id)
                    serviceData[id] = hex(data, start + 16, end)
                }
                0xFF -> if (end - start >= 2) {
                    val company = (data[start].toInt() and 0xFF) or ((data[start + 1].toInt() and 0xFF) shl 8)
                    mfg[company] = hex(data, start + 2, minOf(end, start + 2 + MAX_MANUFACTURER_BYTES))
                }
            }
            i = end
        }
        return Parsed(
            name = completeName ?: shortName,
            flags = flags,
            txPower = txPower,
            manufacturerHex = mfg,
            serviceUuids = uuids.toList(),
            serviceDataHex = serviceData,
        )
    }

    private const val MAX_MANUFACTURER_BYTES = 40

    private fun text(data: ByteArray, start: Int, end: Int): String? {
        val s = String(data, start, end - start, Charsets.UTF_8).filter { it >= ' ' }.trim()
        return s.take(MAX_NAME_CHARS).ifEmpty { null }
    }

    private const val MAX_NAME_CHARS = 60

    private fun uuidList(data: ByteArray, start: Int, end: Int, width: Int): List<String> {
        val out = ArrayList<String>()
        var p = start
        while (p + width <= end) {
            out.add(uuidAt(data, p, width))
            p += width
        }
        return out
    }

    /** A UUID of [width] bytes (2, 4 or 16), sent least significant byte first. */
    private fun uuidAt(data: ByteArray, offset: Int, width: Int): String {
        if (width == 16) {
            val b = ByteArray(16) { data[offset + 15 - it] }
            val h = b.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
            val full = h.substring(0, 8) + "-" + h.substring(8, 12) + "-" + h.substring(12, 16) + "-" +
                h.substring(16, 20) + "-" + h.substring(20)
            return shortForm(full)
        }
        var value = 0L
        for (k in width - 1 downTo 0) value = (value shl 8) or (data[offset + k].toLong() and 0xFF)
        return if (value <= 0xFFFFL) "%04x".format(value) else "%08x".format(value) + BASE_UUID_SUFFIX
    }

    /** A UUID built on the Bluetooth base UUID with 0000 in front is shown as its 4 digits. */
    private fun shortForm(uuid: String): String =
        if (uuid.startsWith("0000") && uuid.endsWith(BASE_UUID_SUFFIX)) uuid.substring(4, 8) else uuid

    private fun hex(data: ByteArray, start: Int, end: Int): String {
        val sb = StringBuilder()
        for (k in start until end) sb.append("%02x".format(data[k].toInt() and 0xFF))
        return sb.toString()
    }

    fun hexOf(data: ByteArray, maxBytes: Int): String = hex(data, 0, minOf(data.size, maxBytes))
}

/**
 * Joins a device's advertisement and scan response (they arrive as separate packets) and decides which packets are
 * worth passing on. A device can advertise ten times a second; the app needs about one reading a second unless
 * something in the data changed. Not thread-safe: use from one thread.
 */
class AdvertMerger(
    private val minGapMillis: Long = DEFAULT_MIN_GAP_MILLIS,
    private val repeatMillis: Long = DEFAULT_REPEAT_MILLIS,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val staleMillis: Long = DEFAULT_STALE_MILLIS,
) {
    private class Entry {
        var adv = ByteArray(0)
        var response = ByteArray(0)
        var addressType = 0
        var connectable = false
        var lastSeen = 0L
        var lastEmit = Long.MIN_VALUE / 2
        var signature = 0
        var emitted = false
    }

    private val entries = HashMap<String, Entry>()
    private var reportsSincePrune = 0

    /** Returns the packet to pass on, or null when this report adds nothing new yet. */
    fun onReport(report: AdvReport, nowMillis: Long): AdvertPacket? {
        if (++reportsSincePrune >= PRUNE_EVERY) {
            reportsSincePrune = 0
            prune(nowMillis)
        }
        val e = entries.getOrPut(report.address) { Entry() }
        e.lastSeen = nowMillis
        if (report.isScanResponse) {
            e.response = report.data
        } else {
            e.adv = report.data
            e.addressType = report.addressType
            e.connectable = report.connectable
        }
        val combined = e.adv + e.response
        val parsed = AdvParser.parse(combined)
        val signature = parsed.signature()
        val gap = nowMillis - e.lastEmit
        if (e.emitted) {
            if (gap < minGapMillis) return null
            if (signature == e.signature && gap < repeatMillis) return null
        }
        e.emitted = true
        e.signature = signature
        e.lastEmit = nowMillis
        return AdvertPacket(
            address = report.address,
            addressType = e.addressType,
            name = parsed.name,
            rssi = report.rssi,
            manufacturerHex = parsed.manufacturerHex,
            serviceUuids = parsed.serviceUuids,
            serviceDataHex = parsed.serviceDataHex,
            txPower = parsed.txPower,
            flags = parsed.flags,
            rawHex = if (combined.isEmpty()) null else AdvParser.hexOf(combined, RAW_BYTES),
            connectable = e.connectable,
        )
    }

    fun clear() {
        entries.clear()
    }

    private fun prune(nowMillis: Long) {
        if (entries.size <= maxEntries) return
        entries.entries.removeAll { nowMillis - it.value.lastSeen > staleMillis }
        // Devices that change address all the time can still fill the table; start over rather than grow.
        if (entries.size > maxEntries) entries.clear()
    }

    companion object {
        const val DEFAULT_MIN_GAP_MILLIS = 250L
        const val DEFAULT_REPEAT_MILLIS = 1_000L
        const val DEFAULT_MAX_ENTRIES = 4_000
        const val DEFAULT_STALE_MILLIS = 5 * 60_000L
        private const val PRUNE_EVERY = 1_000
        private const val RAW_BYTES = 62
    }
}
