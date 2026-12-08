package io.github.tonyispht.devicealert.core.guard

import android.content.Context
import io.github.tonyispht.devicealert.core.AlertKind
import io.github.tonyispht.devicealert.core.Clock
import io.github.tonyispht.devicealert.core.Detection
import io.github.tonyispht.devicealert.core.DeviceNames
import io.github.tonyispht.devicealert.core.IgnoredDevices
import io.github.tonyispht.devicealert.core.MacAddress
import io.github.tonyispht.devicealert.core.MatchType
import io.github.tonyispht.devicealert.core.TrackerWatch
import io.github.tonyispht.devicealert.core.WatchEntry
import io.github.tonyispht.devicealert.core.devicedb.AdvertisementInfo
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentifier
import io.github.tonyispht.devicealert.core.signal.Fingerprint
import io.github.tonyispht.devicealert.scan.WifiScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class GuardLogLine(val atMillis: Long, val alert: GuardAlert)

data class GuardUiState(
    val enabled: Boolean = false,
    val phase: GuardPhase = GuardPhase.OFF,
    val places: List<SavedPlace> = emptyList(),
    val here: PlaceFix? = null,
    val learningName: String? = null,
    val tracked: Int = 0,
    val config: GuardConfig = GuardConfig(),
    val log: List<GuardLogLine> = emptyList(),
    val note: String? = null,
)

/**
 * Runs the [GuardEngine] on what the Home scan and the monitoring service hear, so it keeps working with the app closed
 * while monitoring runs. It does not scan Bluetooth on its own. It also keeps the current place up to date for the
 * tracker alert. Runs on the main thread.
 */
class GuardController(
    context: Context,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val identifier: () -> DeviceIdentifier,
    mine: Flow<IgnoredDevices>,
    hidden: Flow<IgnoredDevices>,
    names: Flow<DeviceNames>,
    trackerAlerts: Flow<Boolean>,
    private val raise: (Detection) -> Unit,
    private val onAlert: (GuardAlert) -> Unit = {},
) {
    private class Heard(
        val name: String?,
        val rssi: Int,
        val manufacturerHex: Map<Int, String>,
        val serviceUuids: List<String>,
        val atMillis: Long,
    )

    private val store = GuardStore(context)
    private val wifi = WifiScanner(context, scope)
    private val engine = GuardEngine(store.config, store.places)
    private val heard = LinkedHashMap<String, Heard>()
    private val wifiHeard = HashMap<String, Long>()
    private var wifiStarted = false
    private var mineSet = IgnoredDevices()
    private var hiddenSet = IgnoredDevices()
    private var deviceNames = DeviceNames()
    private var trackerWanted = false
    private var lastFed = NEVER
    private var lastSample = NEVER
    private val log = ArrayList<GuardLogLine>()

    private val _state = MutableStateFlow(GuardUiState(enabled = store.enabled, config = store.config, places = store.places))
    val state: StateFlow<GuardUiState> = _state.asStateFlow()

    /** Where the phone appears to be, or null when that cannot be told. */
    val placeFix: PlaceFix? get() = engine.book.current

    init {
        scope.launch { mine.collect { mineSet = it } }
        scope.launch { hidden.collect { hiddenSet = it } }
        scope.launch { names.collect { deviceNames = it } }
        scope.launch { trackerAlerts.collect { trackerWanted = it } }
        if (store.enabled) engine.start(clock.nowMillis())
        scope.launch {
            while (true) {
                delay(GuardEngine.SAMPLE_SECONDS * 1000L)
                runCatching { tick() }
            }
        }
        publish()
    }

    /** One Bluetooth device. Also drives the sampling, because timers stall while the phone sleeps. */
    fun offer(
        address: String,
        name: String?,
        rssi: Int,
        manufacturerHex: Map<Int, String> = emptyMap(),
        serviceUuids: List<String> = emptyList(),
        atMillis: Long = clock.nowMillis(),
    ) {
        if (!store.enabled && !trackerWanted) return
        heard[address] = Heard(name, rssi, manufacturerHex, serviceUuids, atMillis)
        lastFed = maxOf(lastFed, atMillis)
        if (clock.nowMillis() - lastSample >= GuardEngine.SAMPLE_SECONDS * 1000L) runCatching { tick() }
    }

    fun setEnabled(on: Boolean) {
        store.enabled = on
        if (on) engine.start(clock.nowMillis()) else engine.stop()
        publish()
    }

    fun setConfig(config: GuardConfig) {
        store.config = config
        engine.config = config
        publish()
    }

    /** Learns where you are now under [name]. */
    fun learn(name: String) {
        engine.learn(name)
        publish()
    }

    fun removePlace(id: Int) {
        engine.book.remove(id)
        store.places = engine.book.saved
        publish()
    }

    /** Applies a restored backup. Places with the same name are replaced. */
    fun restore(enabled: Boolean?, config: GuardConfig?, places: List<SavedPlace>) {
        val merged = engine.book.saved.toMutableList()
        for (p in places) {
            val i = merged.indexOfFirst { it.name.equals(p.name, ignoreCase = true) }
            if (i >= 0) merged[i] = p.copy(id = merged[i].id)
            else merged += p.copy(id = (merged.maxOfOrNull { it.id } ?: 0) + 1)
        }
        engine.book.replaceAll(merged)
        store.places = merged
        config?.let { setConfig(it) }
        enabled?.let { setEnabled(it) }
        publish()
    }

    /** Settings and places for a backup. */
    fun backup(): Triple<Boolean, GuardConfig, List<SavedPlace>> = Triple(store.enabled, store.config, engine.book.saved)

    private fun tick() {
        val now = clock.nowMillis()
        lastSample = now
        heard.entries.removeAll { now - it.value.atMillis > DEVICE_WINDOW_MILLIS }
        val active = (store.enabled || trackerWanted) && now - lastFed <= IDLE_MILLIS
        updateWifi(active)
        if (!active) {
            publish(if (store.enabled) "Waiting for the scanner. Open the home screen or start monitoring." else null)
            return
        }
        wifiHeard.entries.removeAll { now - it.value > WIFI_WINDOW_MILLIS }
        val devices = heard.map { (address, h) -> device(address, h) }
        val wifiNow = wifiHeard.keys.toSet()
        if (!store.enabled) {
            engine.locate(now, devices, wifiNow)
            publish()
            return
        }
        val before = engine.book.saved
        val alerts = engine.sample(now, devices, wifiNow)
        if (engine.book.saved != before) store.places = engine.book.saved
        for (a in alerts) report(a, devices)
        publish()
    }

    private fun device(address: String, h: Heard): GuardDevice {
        val identity = identifier().identify(AdvertisementInfo(address, h.name, h.manufacturerHex, h.serviceUuids))
        val tracker = TrackerWatch.isTracker(identity)
        return GuardDevice(
            key = Fingerprint.guardKey(address, h.name, h.manufacturerHex.keys, h.serviceUuids, tracker),
            label = deviceNames.find(address, h.name)?.name ?: h.name ?: identity.title ?: address,
            rssi = h.rssi,
            tracker = tracker,
            fixed = !Fingerprint.looksRotating(address),
            address = MacAddress.normalize(address) ?: address.uppercase(),
            mine = mineSet.contains(address),
            hidden = hiddenSet.contains(address),
        )
    }

    private fun report(a: GuardAlert, devices: List<GuardDevice>) {
        log.add(0, GuardLogLine(System.currentTimeMillis(), a))
        while (log.size > 50) log.removeAt(log.size - 1)
        onAlert(a)
        val entry = WatchEntry(
            id = if (a.kind == GuardKind.TRACKER) -3001L else -3000L,
            label = "Guard: " + a.label,
            matchType = MatchType.MAC,
            matchValue = a.key,
        )
        val rssi = devices.firstOrNull { it.key == a.key }?.rssi ?: 0
        val why = buildList {
            add(a.detail)
            engine.book.current?.let { add(if (it.saved) "You appear to be at ${it.name}" else "You are somewhere the guard has not learned") }
            if (rssi != 0) add("Signal $rssi dBm")
        }
        raise(Detection(entry, a.key, a.label, rssi, AlertKind.GUARD, why, a.addresses))
    }

    private fun updateWifi(wanted: Boolean) {
        if (wanted && !wifiStarted && wifi.problem() == null) {
            wifiStarted = true
            wifi.start(intervalMillis = WifiScanner.BACKGROUND_INTERVAL_MILLIS) { sightings ->
                val now = clock.nowMillis()
                // The phone hands back old results too; only recent ones say where we are.
                sightings.filter { it.ageMillis <= WIFI_WINDOW_MILLIS && !mineSet.contains(it.bssid) }
                    .forEach { wifiHeard[it.bssid.uppercase()] = now - it.ageMillis }
            }
        } else if (!wanted && wifiStarted) {
            wifiStarted = false
            wifi.stop()
            wifiHeard.clear()
        }
    }

    private fun publish(note: String? = null) {
        _state.value = GuardUiState(
            enabled = store.enabled,
            phase = engine.phase(),
            places = engine.book.saved,
            here = engine.book.current,
            learningName = engine.learningName,
            tracked = engine.trackedCount,
            config = engine.config,
            log = log.toList(),
            note = note,
        )
    }

    private companion object {
        const val DEVICE_WINDOW_MILLIS = 90_000L
        const val WIFI_WINDOW_MILLIS = 180_000L
        const val IDLE_MILLIS = 90_000L
        const val NEVER = -1_000_000_000L
    }
}
