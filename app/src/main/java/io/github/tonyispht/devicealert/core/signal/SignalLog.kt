package io.github.tonyispht.devicealert.core.signal

import io.github.tonyispht.devicealert.core.GeigerModel

/** One signal reading: when (milliseconds on the scanner's clock) and how strong. */
data class SignalSample(val timeMillis: Long, val rssi: Int)

/** Where a packet came from: the phone's own Bluetooth or the USB adapter. Used for the waterfall lanes. */
object SignalSource {
    const val PHONE = "phone"
    const val USB = "usb"
}

/** An immutable copy of everything recorded about one device, for the analysis screens. */
data class SignalSnapshot(
    val address: String,
    val firstSeenMillis: Long,
    val lastSeenMillis: Long,
    val packets: Long,
    val rssi: Int,
    val smoothRssi: Double,
    val peakRssi: Int,
    val samples: List<SignalSample>,
    /** Seconds between consecutive packets from the same source. */
    val intervals: List<Double>,
    /** Packet arrival times, newest last. */
    val packetTimes: List<Long>,
    /** Per source, the readings for the waterfall. */
    val lanes: Map<String, List<SignalSample>>,
    /** Latest reading per source and when it was heard. */
    val latestBySource: Map<String, SignalSample>,
    /** The last few distinct raw advertisements as hex, newest last. */
    val rawPackets: List<String>,
    val txPower: Int?,
) {
    /** Packets per second over the last [windowMillis]. */
    fun rate(nowMillis: Long, windowMillis: Long = 3_000L): Double {
        val from = nowMillis - windowMillis
        val n = packetTimes.count { it >= from }
        return n * 1000.0 / windowMillis
    }

    /** Packets heard in each [bucketMillis] slice, oldest first, for the last [columns] slices ending at [nowMillis]. */
    fun tape(nowMillis: Long, columns: Int, bucketMillis: Long = 200L): List<Int> {
        if (columns <= 0) return emptyList()
        val out = IntArray(columns)
        for (t in packetTimes) {
            val age = ((nowMillis - t) / bucketMillis).toInt()
            if (age in 0 until columns) out[columns - 1 - age]++
        }
        return out.toList()
    }
}

/**
 * Remembers recent signal readings and packets for every device the scanner hears, so the analysis, waterfall, hex feed and
 * trace views have something to draw. Memory only; bounded per device and in total. Feed it from the scanner callbacks.
 */
class SignalLog(
    private val maxDevices: Int = 600,
    private val retainMillis: Long = 10 * 60_000L,
) {
    private class Track(var first: Long) {
        var last = first
        var packets = 0L
        var rssi = -100
        var smooth = -100.0
        var peak = -127
        var tx: Int? = null
        val samples = ArrayDeque<SignalSample>()
        val intervals = ArrayDeque<Double>()
        val times = ArrayDeque<Long>()
        val lanes = HashMap<String, ArrayDeque<SignalSample>>()
        val latest = HashMap<String, SignalSample>()
        val raw = ArrayDeque<String>()
    }

    private val tracks = HashMap<String, Track>()

    /** Records one received packet. [rawHex] is the whole advertisement when known. */
    @Synchronized
    fun record(
        address: String,
        rssi: Int,
        nowMillis: Long,
        source: String = SignalSource.PHONE,
        rawHex: String? = null,
        txPower: Int? = null,
    ) {
        val t = tracks.getOrPut(address) {
            if (tracks.size >= maxDevices) prune(nowMillis, force = true)
            Track(nowMillis)
        }
        val previous = t.latest[source]
        if (previous != null) {
            val gap = (nowMillis - previous.timeMillis) / 1000.0
            if (gap in 0.0..MAX_INTERVAL_SECONDS) {
                t.intervals.addLast(gap)
                while (t.intervals.size > MAX_INTERVALS) t.intervals.removeFirst()
            }
        }
        val sample = SignalSample(nowMillis, rssi)
        t.latest[source] = sample
        t.last = nowMillis
        t.packets++
        t.rssi = rssi
        t.smooth = if (t.packets == 1L) rssi.toDouble() else GeigerModel.smooth(t.smooth, rssi, SMOOTHING)
        if (rssi > t.peak) t.peak = rssi
        if (txPower != null) t.tx = txPower
        t.samples.addLast(sample)
        while (t.samples.size > MAX_SAMPLES) t.samples.removeFirst()
        t.times.addLast(nowMillis)
        while (t.times.size > MAX_TIMES) t.times.removeFirst()
        val lane = t.lanes.getOrPut(source) { ArrayDeque() }
        lane.addLast(sample)
        while (lane.size > MAX_SAMPLES) lane.removeFirst()
        if (rawHex != null && (t.raw.isEmpty() || t.raw.last() != rawHex)) {
            t.raw.addLast(rawHex)
            while (t.raw.size > MAX_RAW) t.raw.removeFirst()
        }
    }

    @Synchronized
    fun snapshot(address: String): SignalSnapshot? {
        val t = tracks[address] ?: return null
        return SignalSnapshot(
            address = address,
            firstSeenMillis = t.first,
            lastSeenMillis = t.last,
            packets = t.packets,
            rssi = t.rssi,
            smoothRssi = t.smooth,
            peakRssi = t.peak,
            samples = t.samples.toList(),
            intervals = t.intervals.toList(),
            packetTimes = t.times.toList(),
            lanes = t.lanes.mapValues { it.value.toList() },
            latestBySource = t.latest.toMap(),
            rawPackets = t.raw.toList(),
            txPower = t.tx,
        )
    }

    /** Smoothed signal of one device, or null if never heard. Cheap; used for list rows. */
    @Synchronized
    fun smooth(address: String): Double? = tracks[address]?.smooth

    @Synchronized
    fun txPower(address: String): Int? = tracks[address]?.tx

    @Synchronized
    fun peak(address: String): Int? = tracks[address]?.peak

    @Synchronized
    fun prune(nowMillis: Long, force: Boolean = false) {
        val cutoff = nowMillis - retainMillis
        tracks.entries.removeAll { it.value.last < cutoff }
        if (force && tracks.size >= maxDevices) {
            val drop = tracks.entries.sortedBy { it.value.last }.take(tracks.size - maxDevices + 50).map { it.key }
            drop.forEach { tracks.remove(it) }
        }
    }

    @Synchronized
    fun clear() = tracks.clear()

    @Synchronized
    fun size(): Int = tracks.size

    companion object {
        const val MAX_SAMPLES = 240
        const val MAX_INTERVALS = 300
        const val MAX_TIMES = 1500
        const val MAX_RAW = 24
        const val MAX_INTERVAL_SECONDS = 10.0
        const val SMOOTHING = 0.3
    }
}
