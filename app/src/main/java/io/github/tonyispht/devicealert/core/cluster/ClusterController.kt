package io.github.tonyispht.devicealert.core.cluster

import android.content.Context
import io.github.tonyispht.devicealert.core.AlertKind
import io.github.tonyispht.devicealert.core.Clock
import io.github.tonyispht.devicealert.core.Detection
import io.github.tonyispht.devicealert.core.HideRules
import io.github.tonyispht.devicealert.core.IgnoredDevices
import io.github.tonyispht.devicealert.core.MacAddress
import io.github.tonyispht.devicealert.core.MatchType
import io.github.tonyispht.devicealert.core.WatchEntry
import io.github.tonyispht.devicealert.core.devicedb.AdvertisementInfo
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentifier
import io.github.tonyispht.devicealert.scan.ClassicDiscovery
import io.github.tonyispht.devicealert.scan.WifiScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ClusterLogLine(val atMillis: Long, val title: String, val detail: String)

data class ClusterUiState(
    val enabled: Boolean = true,
    val classic: Boolean = false,
    val hits: List<ClusterHit> = emptyList(),
    /** Ids of the clusters that make a notification and sound. */
    val alerting: Set<String> = emptySet(),
    val ignoredCount: Int = 0,
    val log: List<ClusterLogLine> = emptyList(),
    val note: String? = null,
)

/**
 * Feeds the [ClusterEngine] with what the Home scan and the monitoring service hear over Bluetooth, and with Wi-Fi
 * networks. It only works while one of those two is scanning. Everything stays on the phone. Runs on the main thread.
 */
class ClusterController(
    context: Context,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val identifier: () -> DeviceIdentifier,
    mine: Flow<IgnoredDevices>,
    hidden: Flow<IgnoredDevices>,
    hideRules: Flow<HideRules>,
    private val vehicleWifiOn: Flow<Boolean>,
    private val raise: (Detection) -> Unit,
    /** Keeps a match that makes no sound in History. */
    private val record: (Detection) -> Unit = {},
) {
    private val prefs = context.applicationContext.getSharedPreferences("clusters", Context.MODE_PRIVATE)
    private val engine = ClusterEngine().apply { ignored = prefs.getStringSet("ignored", emptySet()).orEmpty().toSet() }
    private val wifi = WifiScanner(context, scope)
    private val classic = ClassicDiscovery(context, scope, { o -> offerBluetooth(o.address, o.scanRecordName ?: o.cachedName, o.rssi, countsAsScanning = false) }, {})
    private var wifiStarted = false
    private var lastFed = NEVER
    private var carsScanning = false
    private var mineSet = IgnoredDevices()
    private var hiddenSet = IgnoredDevices()
    private var rules = HideRules()
    private val log = ArrayList<ClusterLogLine>()

    private val _state = MutableStateFlow(snapshot(emptyList(), null))
    val state: StateFlow<ClusterUiState> = _state.asStateFlow()

    init {
        scope.launch { mine.collect { mineSet = it } }
        scope.launch { hidden.collect { hiddenSet = it } }
        scope.launch { hideRules.collect { rules = it } }
        scope.launch { vehicleWifiOn.collect { carsScanning = it } }
        scope.launch {
            while (true) {
                delay(TICK_MILLIS)
                runCatching { tick() }
            }
        }
    }

    private val enabled get() = prefs.getBoolean("enabled", true)
    private val classicWanted get() = prefs.getBoolean("classic", false)

    /** One Bluetooth device. [atMillis] is when it was last heard, on the [Clock] this controller was given. */
    fun offerBluetooth(
        address: String,
        name: String?,
        rssi: Int,
        manufacturerHex: Map<Int, String> = emptyMap(),
        serviceUuids: List<String> = emptyList(),
        atMillis: Long = clock.nowMillis(),
        /** False for this controller's own Classic check, which must not keep itself running after the scan stops. */
        countsAsScanning: Boolean = true,
    ) {
        if (!enabled) return
        if (countsAsScanning) lastFed = maxOf(lastFed, atMillis)
        if (mineSet.contains(address) || hiddenSet.contains(address)) return
        val identity = identifier().identify(AdvertisementInfo(address, name, manufacturerHex, serviceUuids))
        if (!rules.isEmpty() && rules.hides(listOf(name), identity.type)) return
        engine.observe(
            ClusterSignal(
                key = MacAddress.normalize(address) ?: address.uppercase(),
                radio = Radio.BLUETOOTH,
                name = name,
                rssi = rssi,
                vendor = identity.vendor,
                type = identity.type,
                companyIds = manufacturerHex.keys.toSet(),
                serviceUuids = serviceUuids.mapTo(HashSet()) { it.lowercase() },
            ),
            atMillis,
        )
    }

    private fun offerWifi(bssid: String, ssid: String, rssi: Int) {
        if (!enabled || mineSet.contains(bssid) || hiddenSet.contains(bssid)) return
        // One network name often has several radios (2.4 and 5 GHz, or several access points): count it once.
        val key = if (ssid.isNotBlank()) "wifi:$ssid" else "wifi:$bssid"
        engine.observe(ClusterSignal(key, Radio.WIFI, ssid.ifBlank { null }, rssi, vendor = identifier().vendorOf(bssid)), clock.nowMillis())
    }

    private fun tick() {
        val now = clock.nowMillis()
        val scanning = enabled && now - lastFed <= IDLE_MILLIS
        classic.update(shouldRun = scanning && classicWanted, isScreenOn = true)
        if (!enabled) {
            stopWifi()
            publish(emptyList())
            return
        }
        if (!scanning) {
            publish(emptyList(), "Waiting for the scanner. Open the home screen or start monitoring.")
            return
        }
        val problem = wifi.problem()
        if (problem == null && !wifiStarted) {
            wifiStarted = true
            // The Cars scan asks for Wi-Fi scans itself when it is on; asking twice would use up Android's allowance.
            wifi.start(shouldRequestScan = { clock.nowMillis() - lastFed <= IDLE_MILLIS && !carsScanning }) { list ->
                list.forEach { offerWifi(it.bssid, it.ssid, it.rssi) }
            }
        }
        val hits = engine.evaluate(now)
        val alerting = alertingIds()
        for (hit in engine.newAlerts(hits, now)) {
            val title = "${hit.confidence.label}: ${hit.def.title}"
            val detail = hit.evidence.joinToString(", ") { it.clue }
            log.add(0, ClusterLogLine(System.currentTimeMillis(), title, detail))
            while (log.size > 50) log.removeAt(log.size - 1)
            val loud = hit.def.id in alerting
            val address = "CLUSTER:" + hit.def.id
            val entry = WatchEntry(
                id = FIRST_ENTRY_ID - ClusterCatalog.all.indexOfFirst { it.id == hit.def.id },
                label = "$title ($detail)",
                matchType = MatchType.MAC,
                matchValue = address,
            )
            val why = hit.evidence.map { "${it.clue}: ${it.device}" + (if (it.count > 1) " (${it.count} devices)" else "") + ", ${it.rssi} dBm" }
            val detection = Detection(
                entry, address, hit.def.title, hit.evidence.maxOf { it.rssi },
                if (loud) AlertKind.CLUSTER else AlertKind.CLUSTER_QUIET, why, hit.evidence.flatMap { it.keys },
            )
            if (loud) raise(detection) else record(detection)
        }
        publish(hits, if (problem != null) "Wi-Fi networks are not being checked: turn on Wi-Fi and location." else null)
    }

    private fun stopWifi() {
        if (!wifiStarted) return
        wifiStarted = false
        wifi.stop()
    }

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean("enabled", on).apply()
        if (!on) {
            engine.clear()
            stopWifi()
            classic.update(shouldRun = false, isScreenOn = true)
        }
        publish(emptyList())
    }

    fun setClassic(on: Boolean) {
        prefs.edit().putBoolean("classic", on).apply()
        publish(_state.value.hits)
    }

    fun setAlerting(id: String, on: Boolean) {
        val ids = alertingIds().toMutableSet().apply { if (on) add(id) else remove(id) }
        prefs.edit().putStringSet("alerting", ids).apply()
        publish(_state.value.hits)
    }

    /** "Not this one": these devices or networks no longer count towards any cluster. */
    fun ignore(keys: List<String>) = setIgnored(engine.ignored + keys)

    fun clearIgnored() = setIgnored(emptySet())

    private fun setIgnored(keys: Set<String>) {
        engine.ignored = keys
        prefs.edit().putStringSet("ignored", keys).apply()
        publish(engine.evaluate(clock.nowMillis()))
    }

    /** Switches and "Not this" picks, for a backup. */
    fun backup(): Map<String, String> = buildMap {
        put("enabled", enabled.toString())
        put("classic", classicWanted.toString())
        put("alerting", alertingIds().joinToString(","))
        put("ignored", engine.ignored.joinToString("\u001F") { it.filterNot { c -> c == '\t' || c == '\n' || c == '\r' || c == '\u001F' } })
    }

    /** Applies a restored backup. "Not this" picks are added to the ones already here. */
    fun restore(map: Map<String, String>) {
        map["enabled"]?.toBooleanStrictOrNull()?.let { setEnabled(it) }
        map["classic"]?.toBooleanStrictOrNull()?.let { setClassic(it) }
        map["alerting"]?.let { ids -> prefs.edit().putStringSet("alerting", ids.split(",").filterTo(HashSet()) { it.isNotBlank() }).apply() }
        map["ignored"]?.let { keys -> ignore(keys.split('\u001F').filter { it.isNotEmpty() }) }
        publish(_state.value.hits)
    }

    /** Safety clusters make a sound until the user chooses otherwise; the others are shown quietly. */
    private fun alertingIds(): Set<String> =
        prefs.getStringSet("alerting", null)?.toSet() ?: ClusterCatalog.all.filter { it.group == ClusterGroup.SAFETY }.mapTo(HashSet()) { it.id }

    private fun snapshot(hits: List<ClusterHit>, note: String?) =
        ClusterUiState(enabled, classicWanted, hits, alertingIds(), prefs.getStringSet("ignored", emptySet()).orEmpty().size, log.toList(), note)

    private fun publish(hits: List<ClusterHit>, note: String? = null) {
        _state.value = snapshot(hits, note)
    }

    private companion object {
        const val TICK_MILLIS = 5_000L
        const val IDLE_MILLIS = 60_000L
        const val NEVER = -1_000_000_000L
        const val FIRST_ENTRY_ID = -4000L
    }
}
