package io.github.tonyispht.devicealert.data

import io.github.tonyispht.devicealert.core.AppleGrouping
import io.github.tonyispht.devicealert.core.CollectionAggregator
import io.github.tonyispht.devicealert.core.CollectionClues
import io.github.tonyispht.devicealert.core.CollectionSighting
import io.github.tonyispht.devicealert.core.IdentityFields
import io.github.tonyispht.devicealert.core.devicedb.AddressKind
import io.github.tonyispht.devicealert.core.devicedb.AdvertisementInfo
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Feeds the device collection from the Home scan and the monitoring service. Both call [onAdvert] for every
 * advertisement; this class keeps that cheap (one sample per device every [SAMPLE_EVERY_MILLIS], no database call)
 * and writes to the database in one batch about every [FLUSH_EVERY_MILLIS]. Everything stays on the phone.
 */
class CollectionCollector(
    private val repository: SeenDeviceRepository,
    private val identifier: () -> DeviceIdentifier,
    private val scope: CoroutineScope,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val aggregator: CollectionAggregator = CollectionAggregator(),
) {
    private val lastSample = ConcurrentHashMap<String, Long>()
    private val flushLock = Mutex()
    private var loop: Job? = null

    /** Model numbers read from devices, by address. Used to identify devices better. */
    @Volatile private var readModels: Map<String, String> = emptyMap()

    private val _newDevices = MutableSharedFlow<Set<String>>(extraBufferCapacity = 8)

    /** Addresses of single devices added to the collection by the latest flush. */
    val newDevices: SharedFlow<Set<String>> = _newDevices

    fun setReadModels(models: Map<String, String>) {
        readModels = models
    }

    /** Remembers a name and model read from a device, in memory and with its collection row if it has one. */
    fun noteRead(address: String, name: String?, model: String?) {
        if (model != null) readModels = readModels + (address to model)
        scope.launch { runCatching { repository.setReadInfo(address, name, model) } }
    }

    /** Drops what was collected but not yet written, so "Forget collection" is not undone by the next flush. */
    fun forgetPending() {
        aggregator.clear()
        lastSample.clear()
    }

    /** Called after "forget saved names and models". */
    fun clearReads() {
        readModels = emptyMap()
    }

    /** One advertisement. Safe to call from a scan callback: no database access and little work. */
    fun onAdvert(
        address: String,
        name: String?,
        rssi: Int,
        manufacturerHex: Map<Int, String>,
        serviceUuids: List<String>,
        /** For devices not heard over Bluetooth (vehicle Wi-Fi): the type and title to record instead of the database's. */
        typeOverride: String? = null,
        titleOverride: String? = null,
    ) {
        val now = wallClock()
        val last = lastSample[address]
        if (last != null && now - last < SAMPLE_EVERY_MILLIS) return
        lastSample[address] = now
        if (lastSample.size > MAX_TRACKED) lastSample.clear()
        val model = readModels[address]
        val id = identifier().identify(AdvertisementInfo(address, name, manufacturerHex, serviceUuids, model))
        val kind = when (id.addressKind) {
            AddressKind.UNKNOWN -> if (AppleGrouping.isRandomAddress(address)) AddressKind.RANDOM else AddressKind.PUBLIC
            else -> id.addressKind
        }
        aggregator.onSighting(
            CollectionSighting(
                address = address,
                name = name?.takeIf { it.isNotBlank() },
                rssi = rssi,
                title = titleOverride ?: id.title,
                vendor = id.vendor,
                type = typeOverride ?: id.type,
                model = model,
                addressKind = kind,
                clueMfr = CollectionClues.encodeMfr(manufacturerHex),
                clueServices = CollectionClues.encodeServices(serviceUuids),
            ),
            now,
        )
        ensureLoop()
    }

    private fun ensureLoop() {
        if (loop?.isActive == true) return
        synchronized(this) {
            if (loop?.isActive == true) return
            loop = scope.launch {
                var idle = 0
                while (idle < IDLE_CYCLES) {
                    delay(FLUSH_EVERY_MILLIS)
                    if (aggregator.hasWork()) {
                        runCatching { flush() }
                        idle = 0
                    } else {
                        idle++
                    }
                }
            }
        }
    }

    /** Writes what has been collected so far. Call when scanning stops so nothing is lost. */
    suspend fun flush() = flushLock.withLock {
        val now = wallClock()
        val batch = aggregator.drain(now)
        if (batch.isEmpty()) return@withLock
        val fresh = repository.applyDeltas(batch, now)
        if (fresh.isNotEmpty()) _newDevices.tryEmit(fresh)
    }

    fun flushSoon() {
        scope.launch { runCatching { flush() } }
    }

    /** Works the type, vendor and category out again from the stored clues. Returns how many devices changed. */
    suspend fun reidentifyAll(): Int = repository.reidentify { r ->
        if (r.isGroup) return@reidentify null
        // Vehicle Wi-Fi rows were not identified from Bluetooth; keep what the Wi-Fi match recorded.
        if (r.type == io.github.tonyispht.devicealert.core.VehicleWifi.COLLECTION_TYPE) return@reidentify null
        val ad = AdvertisementInfo(
            r.address,
            r.name ?: r.readName,
            CollectionClues.decodeMfr(r.clueMfr),
            CollectionClues.decodeServices(r.clueServices),
            r.model,
        )
        val id = identifier().identify(ad)
        IdentityFields(id.vendor, id.type, null, id.title)
    }

    companion object {
        const val SAMPLE_EVERY_MILLIS = 2_000L
        const val FLUSH_EVERY_MILLIS = 30_000L
        private const val IDLE_CYCLES = 3
        private const val MAX_TRACKED = 5_000
    }
}
