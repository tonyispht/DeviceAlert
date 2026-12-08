package io.github.tonyispht.devicealert.core.follow

import android.content.Context
import io.github.tonyispht.devicealert.core.DeviceNames
import io.github.tonyispht.devicealert.core.IgnoredDevices
import io.github.tonyispht.devicealert.core.MacAddress
import io.github.tonyispht.devicealert.core.TrackerWatch
import io.github.tonyispht.devicealert.core.devicedb.AdvertisementInfo
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentifier
import io.github.tonyispht.devicealert.core.signal.Fingerprint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.TimeZone

/**
 * Follower memory: feeds a [FollowBook] from the Home scan and the monitoring service and keeps it in a private file.
 * Runs on the main thread; the file is written in the background.
 */
class FollowController(
    context: Context,
    private val scope: CoroutineScope,
    private val identifier: () -> DeviceIdentifier,
    mine: Flow<IgnoredDevices>,
    hidden: Flow<IgnoredDevices>,
    names: Flow<DeviceNames>,
    wanted: Flow<Boolean>,
    private val position: () -> Pair<Double, Double>?,
    private val place: () -> String?,
) {
    private val file = File(context.applicationContext.filesDir, "followers.tsv")
    private val book = FollowBook(runCatching { FollowCodec.decode(file.readText()) }.getOrDefault(emptyList()))
    private var mineSet = IgnoredDevices()
    private var hiddenSet = IgnoredDevices()
    private var deviceNames = DeviceNames()
    private var enabled = false
    private var dirty = false
    private val lastSample = HashMap<String, Long>()

    private val _records = MutableStateFlow(book.all)
    val records: StateFlow<List<FollowRecord>> = _records.asStateFlow()

    init {
        scope.launch { mine.collect { set -> mineSet = set; dropMine() } }
        scope.launch { hidden.collect { hiddenSet = it } }
        scope.launch { names.collect { deviceNames = it } }
        scope.launch { wanted.collect { enabled = it } }
        scope.launch {
            while (true) {
                delay(SAVE_MILLIS)
                if (dirty) {
                    book.prune(System.currentTimeMillis())
                    save()
                }
            }
        }
    }

    /** One Bluetooth device heard just now. */
    fun offer(address: String, name: String?, rssi: Int, manufacturerHex: Map<Int, String>, serviceUuids: List<String>) {
        if (!enabled || rssi < NEAR_DBM) return
        val mac = MacAddress.normalize(address) ?: address.uppercase()
        if (mineSet.contains(mac) || hiddenSet.contains(mac)) return
        val now = System.currentTimeMillis()
        val last = lastSample[mac]
        if (last != null && now - last in 0 until SAMPLE_MILLIS) return
        if (lastSample.size > MAX_SAMPLED) lastSample.clear()
        lastSample[mac] = now
        val identity = identifier().identify(AdvertisementInfo(mac, name, manufacturerHex, serviceUuids))
        val tracker = TrackerWatch.isTracker(identity)
        // A nameless device that changes address looks like every other of its kind; remembering it would merge strangers.
        if (!tracker && Fingerprint.looksRotating(mac) && name.isNullOrBlank()) return
        val key = Fingerprint.guardKey(mac, name, manufacturerHex.keys, serviceUuids, tracker)
        val label = deviceNames.find(mac, name)?.name ?: name ?: identity.title ?: mac
        val day = (now + TimeZone.getDefault().getOffset(now)) / 86_400_000L
        book.observe(key, mac, label, tracker, now, day, position(), place())
        dirty = true
    }

    fun forget(key: String) {
        book.remove(key)
        save()
    }

    fun forgetPositions(address: String?) {
        book.forgetPositions(address)
        save()
    }

    fun clear() {
        book.clear()
        save()
    }

    fun find(address: String): FollowRecord? = book.find(address)

    /** Pushes the latest records to the screens. */
    fun publish() {
        _records.value = book.all
    }

    private fun dropMine() {
        val own = book.all.filter { mineSet.contains(it.address) }
        if (own.isEmpty()) return
        own.forEach { book.remove(it.key) }
        save()
    }

    fun save() {
        dirty = false
        val snapshot = book.all
        _records.value = snapshot
        scope.launch(Dispatchers.IO) {
            synchronized(file) {
                runCatching {
                    val temp = File(file.path + ".tmp")
                    temp.writeText(FollowCodec.encode(snapshot))
                    if (!temp.renameTo(file)) file.writeText(temp.readText())
                }
            }
        }
    }

    private companion object {
        const val NEAR_DBM = -85
        const val SAMPLE_MILLIS = 15_000L
        const val SAVE_MILLIS = 60_000L
        const val MAX_SAMPLED = 4_000
    }
}
