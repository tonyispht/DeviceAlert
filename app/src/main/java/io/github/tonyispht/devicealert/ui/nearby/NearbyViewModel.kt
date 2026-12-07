package io.github.tonyispht.devicealert.ui.nearby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tonyispht.devicealert.core.AppleGrouping
import io.github.tonyispht.devicealert.core.NearbyOrder
import io.github.tonyispht.devicealert.core.DeviceCategory
import io.github.tonyispht.devicealert.core.FollowDevice
import io.github.tonyispht.devicealert.core.NearbySortMode
import io.github.tonyispht.devicealert.core.WatchEntry
import io.github.tonyispht.devicealert.core.devicedb.AdvertisementInfo
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentifier
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentity
import io.github.tonyispht.devicealert.core.DeviceName
import io.github.tonyispht.devicealert.core.DeviceNames
import io.github.tonyispht.devicealert.data.DeviceNameRepository
import io.github.tonyispht.devicealert.core.IgnoredDevices
import io.github.tonyispht.devicealert.data.IgnoredDeviceRepository
import io.github.tonyispht.devicealert.data.SeenDeviceRepository
import io.github.tonyispht.devicealert.data.WatchListRepository
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.core.TrackerWatch
import io.github.tonyispht.devicealert.scan.NearbyDevice
import io.github.tonyispht.devicealert.scan.NearbyScanner
import io.github.tonyispht.devicealert.scan.NearbyStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class NearbyViewModel(
    private val scanner: NearbyScanner,
    private val watchList: WatchListRepository,
    private val identifier: DeviceIdentifier,
    private val deviceNames: DeviceNameRepository,
    private val seenDevices: SeenDeviceRepository,
    private val ignoredDevices: IgnoredDeviceRepository,
    private val settingsRepository: io.github.tonyispht.devicealert.data.SettingsRepository,
    private val readName: suspend (String) -> io.github.tonyispht.devicealert.scan.GattIdentity?,
    private val resolvedNameStore: io.github.tonyispht.devicealert.data.ResolvedNameRepository,
    private val sensors: io.github.tonyispht.devicealert.data.SensorRepository,
    private val onSensorAlert: (io.github.tonyispht.devicealert.core.Detection) -> Unit,
    private val userRules: io.github.tonyispht.devicealert.data.UserRuleRepository,
    private val collector: io.github.tonyispht.devicealert.data.CollectionCollector,
    private val hiddenDevices: io.github.tonyispht.devicealert.data.HiddenDeviceRepository,
) : ViewModel() {

    /** Changes whenever the rules change (taught or downloaded), so lists can look their titles up again. */
    val identifierRevision: StateFlow<Int> = identifier.revision

    private fun adOf(device: NearbyDevice) =
        AdvertisementInfo(device.address, device.name, device.manufacturerHex, device.serviceUuids, _resolvedModels.value[device.address])

    /** Clues from this device that could recognize more like it, for "Teach the app". */
    fun teachPatterns(device: NearbyDevice) = io.github.tonyispht.devicealert.core.UserRules.patternsFor(adOf(device))

    /** Saves "devices like this are a [type] [model]". */
    fun teach(pattern: io.github.tonyispht.devicealert.core.RulePattern, type: String, model: String) {
        val t = io.github.tonyispht.devicealert.core.UserRules.clean(type)
        if (t.isEmpty()) return
        onGameAction(io.github.tonyispht.devicealert.core.GameAction.LEARN)
        viewModelScope.launch {
            userRules.add(io.github.tonyispht.devicealert.core.UserRule(pattern.kind, pattern.pattern, t, io.github.tonyispht.devicealert.core.UserRules.clean(model)))
        }
    }

    /** Names read from devices over a connection, by address. Kept for this run of the app. */
    private val _resolvedNames = MutableStateFlow<Map<String, String>>(emptyMap())
    private val _resolvedModels = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Model numbers read from devices (for example "MacBookPro17,1"), by address. Saved on the phone. */
    val resolvedModels: StateFlow<Map<String, String>> = _resolvedModels

    /** Keeps what "Read details" found: the device's own name (when it did not advertise one) and model number. */
    fun saveRead(address: String, name: String?, model: String?) {
        val cleanName = io.github.tonyispht.devicealert.core.NameResolution.clean(name)
        val cleanModel = model?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("(") }?.take(60)
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            if (cleanName != null) {
                _resolvedNames.value = _resolvedNames.value + (address to cleanName)
                runCatching { resolvedNameStore.save(address, cleanName, now) }
            }
            if (cleanModel != null) {
                _resolvedModels.value = _resolvedModels.value + (address to cleanModel)
                runCatching { resolvedNameStore.saveModel(address, cleanModel, now) }
            }
            if (cleanName != null || cleanModel != null) collector.noteRead(address, cleanName, cleanModel)
            if (!_paused.value) refresh()
        }
    }

    private val nameAttempts = HashMap<String, io.github.tonyispht.devicealert.core.NameResolution.Attempt>()
    private val autoReadNames: StateFlow<Boolean> =
        settingsRepository.settings.map { it.autoReadNames }.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private fun withResolved(d: NearbyDevice): NearbyDevice =
        if (d.name.isNullOrBlank()) _resolvedNames.value[d.address]?.let { d.copy(name = it) } ?: d else d


    /** Devices marked "this is mine". */
    val ignored: StateFlow<IgnoredDevices> =
        ignoredDevices.ignored.stateIn(viewModelScope, SharingStarted.Eagerly, IgnoredDevices())

    fun markMine(address: String, label: String) {
        viewModelScope.launch { ignoredDevices.add(address, label) }
    }

    fun unmarkMine(address: String) {
        viewModelScope.launch { ignoredDevices.remove(address) }
    }

    /** Devices the user chose to ignore. They are left out of the list and never play the new-device sound. */
    val hidden: StateFlow<IgnoredDevices> =
        hiddenDevices.hidden.stateIn(viewModelScope, SharingStarted.Eagerly, IgnoredDevices())

    fun hideDevice(address: String, label: String) {
        viewModelScope.launch { hiddenDevices.add(address, label) }
    }

    /** Hide rules by name or type. */
    val hideRules: StateFlow<io.github.tonyispht.devicealert.core.HideRules> =
        hiddenDevices.rules.stateIn(viewModelScope, SharingStarted.Eagerly, io.github.tonyispht.devicealert.core.HideRules())

    fun addHideRule(rule: io.github.tonyispht.devicealert.core.HideRule) {
        viewModelScope.launch { hiddenDevices.addRule(rule) }
    }

    /** True when a rule by name or type hides [device]. */
    fun hiddenByRule(device: NearbyDevice): Boolean {
        val rules = hideRules.value
        if (rules.isEmpty()) return false
        return rules.hides(listOf(device.name, names.value.find(device.address, device.name)?.name), identify(device).type)
    }

    fun unhideDevice(address: String) {
        viewModelScope.launch { hiddenDevices.remove(address) }
    }

    private val _devices = MutableStateFlow<List<NearbyDevice>>(emptyList())

    /** The list the screen shows: refreshed at most every 1.5 s, so rows hold still long enough to tap. */
    val devices: StateFlow<List<NearbyDevice>> = _devices
    val status: StateFlow<NearbyStatus> = scanner.status

    private val _sortMode = MutableStateFlow(NearbySortMode.SIGNAL)
    val sortMode: StateFlow<NearbySortMode> = _sortMode

    private val _category = MutableStateFlow<DeviceCategory?>(null)
    val category: StateFlow<DeviceCategory?> = _category

    /** Categories of the devices in range right now, with how many of each, for the filter chips. */
    private val _categoryCounts = MutableStateFlow<Map<DeviceCategory, Int>>(emptyMap())
    val categoryCounts: StateFlow<Map<DeviceCategory, Int>> = _categoryCounts

    fun setCategory(value: DeviceCategory?) {
        _category.value = value
        refresh()
    }

    private val _hideUnnamed = MutableStateFlow(false)
    val hideUnnamed: StateFlow<Boolean> = _hideUnnamed

    private val _groupApple = MutableStateFlow(true)
    val groupApple: StateFlow<Boolean> = _groupApple

    private val _groupRotating = MutableStateFlow(true)
    val groupRotating: StateFlow<Boolean> = _groupRotating

    fun setGroupRotating(value: Boolean) {
        _groupRotating.value = value
        if (!_paused.value) refresh()
    }

    private val _linked = MutableStateFlow<Map<String, List<NearbyDevice>>>(emptyMap())

    /** For each shown row, the other rows it is probably the same Apple device as. A guess. */
    val linked: StateFlow<Map<String, List<NearbyDevice>>> = _linked

    private val trackerWatch = TrackerWatch()
    private var lastGroups: Map<String, List<String>> = emptyMap()
    private var establishedHistory = false

    private val _trackers = MutableStateFlow<Set<String>>(emptySet())

    /** Addresses of tracker-type signals that have stayed near for a long time. A heuristic. */
    val trackers: StateFlow<Set<String>> = _trackers

    private val _newDevices = MutableStateFlow<Set<String>>(emptySet())

    /** Devices with a stable address seen for the first time since the history was established. */
    val newDevices: StateFlow<Set<String>> = _newDevices

    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = _paused

    val entries: StateFlow<List<WatchEntry>> =
        watchList.entries.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Names the user gave to devices (by address or by advertised name). */
    val names: StateFlow<DeviceNames> =
        deviceNames.names.stateIn(viewModelScope, SharingStarted.Eagerly, DeviceNames())

    private val knownAddresses = HashSet<String>()
    private val _newDeviceEvents = kotlinx.coroutines.flow.MutableSharedFlow<Int>(extraBufferCapacity = 64, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)

    /** Emits once for every device the moment it appears for the first time since the scan started (a rescan starts fresh). */
    val newDeviceEvents: kotlinx.coroutines.flow.SharedFlow<Int> = _newDeviceEvents

    /** Newest sensor value per device and kind, and when it was heard (monotonic), for the alert rules. */
    private val latestSensor = HashMap<String, Pair<Double, Long>>()
    private val ruleFiredAt = HashMap<Long, Long>()
    private val _sensorsNearby = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** True while a weather sensor is being heard, so the Sensors button can glow. */
    val sensorsNearby: StateFlow<Boolean> get() = _sensorsNearby
    private val sensorRules: StateFlow<List<io.github.tonyispht.devicealert.core.SensorRule>> =
        sensors.rules.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        // "Forget saved names and models" in Settings also empties what is held here.
        viewModelScope.launch {
            resolvedNameStore.cleared.collect {
                _resolvedNames.value = emptyMap()
                _resolvedModels.value = emptyMap()
                nameAttempts.clear()
            }
        }
        // Names read in earlier runs come back first, so those devices are never connected to again.
        viewModelScope.launch {
            val saved = runCatching { resolvedNameStore.load() }.getOrDefault(emptyMap())
            if (saved.isNotEmpty()) _resolvedNames.value = saved + _resolvedNames.value
            val models = runCatching { resolvedNameStore.loadModels() }.getOrDefault(emptyMap())
            if (models.isNotEmpty()) _resolvedModels.value = models + _resolvedModels.value
        }
        // Every few seconds: store what weather sensors broadcast (one value a minute per device) and check the sensor alert rules.
        viewModelScope.launch {
            var trimmed = false
            while (true) {
                delay(5_000)
                if (scanner.status.value != NearbyStatus.SCANNING) {
                    _sensorsNearby.value = false
                    continue
                }
                val mono = MonotonicClock.nowMillis()
                val wall = System.currentTimeMillis()
                for (d in scanner.devices.value) {
                    if (d.manufacturerHex.isEmpty() && d.serviceDataHex.isEmpty()) continue
                    val values = io.github.tonyispht.devicealert.core.SensorHistory.extract(
                        io.github.tonyispht.devicealert.core.devicedb.AdvDecoder.decode(d.manufacturerHex, d.serviceDataHex, d.name),
                    )
                    if (values.isEmpty()) continue
                    for ((k, v) in values) latestSensor[d.address + "|" + k.name] = v to d.lastSeenMillis
                    runCatching { sensors.record(d.address, values, wall) }
                }
                _sensorsNearby.value = io.github.tonyispht.devicealert.core.SensorHistory.anyLive(latestSensor, mono)
                if (!trimmed) { trimmed = true; runCatching { sensors.trim(wall) } }
                evaluateSensorRules(mono)
            }
        }
        // One quick name-only connection at a time to unnamed devices, strongest first.
        viewModelScope.launch {
            while (true) {
                delay(2_000)
                if (!autoReadNames.value || scanner.status.value != NearbyStatus.SCANNING) continue
                val now = MonotonicClock.nowMillis()
                val known = names.value
                val candidates = scanner.devices.value.map { d ->
                    val id = identify(d)
                    io.github.tonyispht.devicealert.core.NameResolution.Candidate(
                        address = d.address, rssi = d.rssi, lastSeenAgoMillis = now - d.lastSeenMillis, connectable = d.connectable,
                        named = !d.name.isNullOrBlank() || _resolvedNames.value.containsKey(d.address) || known.find(d.address, d.name) != null,
                        hasModel = _resolvedModels.value.containsKey(d.address),
                        skip = d.manufacturerHex.containsKey(AppleGrouping.APPLE_COMPANY_ID) || TrackerWatch.isTracker(id),
                    )
                }
                val next = io.github.tonyispht.devicealert.core.NameResolution.pickNext(candidates, nameAttempts, now) ?: continue
                nameAttempts[next] = io.github.tonyispht.devicealert.core.NameResolution.Attempt((nameAttempts[next]?.count ?: 0) + 1, now)
                val wasNamed = candidates.firstOrNull { it.address == next }?.named == true
                val identity = runCatching { readName(next) }.getOrNull()
                if (identity != null) {
                    // It connected: no need to try this device again, even if it had no name or model to give.
                    nameAttempts[next] = io.github.tonyispht.devicealert.core.NameResolution.Attempt(2, now)
                    saveRead(next, if (wasNamed) null else identity.name, identity.model)
                }
            }
        }
        // Watch every scanner update, not the slower list refresh, so a new device is announced immediately.
        viewModelScope.launch {
            scanner.devices.collect { list -> list.forEach { if (knownAddresses.add(it.address) && !hidden.value.contains(it.address) && !ignored.value.contains(it.address) && !hiddenByRule(it)) _newDeviceEvents.tryEmit(1) } }
        }
        // Hiding or showing a device changes the list at once, even while it is paused.
        viewModelScope.launch { hidden.collect { refresh() } }
        viewModelScope.launch { hideRules.collect { refresh() } }
        viewModelScope.launch { establishedHistory = runCatching { seenDevices.count() >= ESTABLISHED_ROWS }.getOrDefault(false) }
        // Devices the collection just gained are announced as new, once the collection is no longer nearly empty.
        viewModelScope.launch {
            collector.newDevices.collect { fresh ->
                if (establishedHistory && fresh.isNotEmpty()) {
                    _newDevices.value = _newDevices.value + fresh.filterTo(HashSet()) { !AppleGrouping.isRandomAddress(it) }
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                if (!_paused.value) refresh()
                // Show the first results quickly, then settle to the slower pace.
                delay(if (_devices.value.isEmpty()) 300L else NearbyOrder.REFRESH_MILLIS)
            }
        }
    }

    private fun evaluateSensorRules(mono: Long) {
        for (rule in sensorRules.value) {
            val hit = latestSensor[rule.address + "|" + rule.kind.name]
            val latest = hit?.first
            val age = hit?.let { mono - it.second }
            if (!io.github.tonyispht.devicealert.core.SensorRules.violated(rule, latest, age)) continue
            val last = ruleFiredAt[rule.id]
            if (last != null && mono - last < SENSOR_ALERT_COOLDOWN_MILLIS) continue
            ruleFiredAt[rule.id] = mono
            val entry = io.github.tonyispht.devicealert.core.WatchEntry(
                id = io.github.tonyispht.devicealert.core.SensorRules.entryIdFor(rule.id),
                label = rule.deviceLabel + ": " + io.github.tonyispht.devicealert.core.SensorRules.describe(rule, latest),
                matchType = io.github.tonyispht.devicealert.core.MatchType.MAC,
                matchValue = rule.address,
            )
            onSensorAlert(io.github.tonyispht.devicealert.core.Detection(entry, rule.address, rule.deviceLabel, 0))
        }
    }

    /** Set by the screen that owns this model so game progress can be recorded. */
    var gameSink: ((io.github.tonyispht.devicealert.core.GameAction) -> Unit)? = null
    private fun onGameAction(a: io.github.tonyispht.devicealert.core.GameAction) { gameSink?.invoke(a) }

    /** Receives the list on every refresh; the Guard uses it. Set by the screen that owns this model. */
    var guardSink: ((List<io.github.tonyispht.devicealert.core.guard.GuardDevice>) -> Unit)? = null
    var clusterSink: ((List<NearbyDevice>) -> Unit)? = null

    private fun refresh() {
        val known = names.value
        fun shownName(d: NearbyDevice) = known.find(d.address, d.name)?.name ?: d.name
        val everything = scanner.devices.value.map { withResolved(it) }
        trackNearby(everything)
        val hiddenNow = hidden.value
        val rulesNow = hideRules.value
        val all = if (hiddenNow.entries.isEmpty() && rulesNow.isEmpty()) everything
        else everything.filterNot { hiddenNow.contains(it.address) || hiddenByRule(it) }
        var visible = all.filter { !_hideUnnamed.value || !shownName(it).isNullOrBlank() }
        _categoryCounts.value = visible.mapNotNull { DeviceCategory.of(identify(it).type) }.groupingBy { it }.eachCount()
        _category.value?.let { wanted -> visible = visible.filter { DeviceCategory.of(identify(it).type) == wanted } }
        if (_groupApple.value) {
            val groups = AppleGrouping.group(visible, { identify(it).title }, lastGroups)
            lastGroups = groups.mapValues { (_, v) -> v.map { it.address } }
            val hidden = groups.values.flatten().mapTo(HashSet()) { it.address }
            visible = visible.filter { it.address !in hidden }
            _linked.value = groups
        } else {
            lastGroups = emptyMap()
            _linked.value = emptyMap()
        }
        if (_groupRotating.value) {
            // Devices that change their address but advertise the same things count as one: keep the strongest, link the rest.
            val byPrint = visible.groupBy { fingerprintOf(it) }.filterKeys { it.startsWith("fp:") }.filterValues { it.size > 1 }
            if (byPrint.isNotEmpty()) {
                val extra = HashMap<String, List<NearbyDevice>>()
                val drop = HashSet<String>()
                for (members in byPrint.values) {
                    val keep = members.maxBy { it.rssi }
                    val others = members.filter { it.address != keep.address }
                    extra[keep.address] = others
                    others.forEach { drop += it.address }
                }
                visible = visible.filter { it.address !in drop }
                _linked.value = _linked.value + extra
            }
        }
        _devices.value = NearbyOrder.sort(
            visible, _sortMode.value, { it.rssi }, { it.firstSeenMillis }, { shownName(it) }, { it.address },
        )
    }

    /** Feeds the tracker check and the device collection from the unfiltered scan results. */
    private fun fingerprintOf(d: NearbyDevice): String =
        io.github.tonyispht.devicealert.core.signal.Fingerprint.key(d.address, d.name, d.manufacturerHex.keys, d.serviceUuids)

    private fun trackNearby(all: List<NearbyDevice>) {
        val now = MonotonicClock.nowMillis()
        clusterSink?.invoke(all)
        guardSink?.invoke(
            all.filter { it.rssi >= -95 }.map {
                val fp = fingerprintOf(it)
                io.github.tonyispht.devicealert.core.guard.GuardDevice(
                    key = fp,
                    label = (names.value.find(it.address, it.name)?.name ?: it.name) ?: identify(it).title ?: it.address,
                    rssi = it.rssi,
                    tracker = TrackerWatch.isTracker(identify(it)),
                    fixed = !io.github.tonyispht.devicealert.core.signal.Fingerprint.looksRotating(it.address),
                )
            },
        )
        for (d in all) {
            if (d.manufacturerHex.isEmpty() && d.serviceUuids.isEmpty()) continue
            if (TrackerWatch.isTracker(identify(d))) trackerWatch.onSighting(d.address, d.rssi, d.lastSeenMillis)
        }
        _trackers.value = all.filter { trackerWatch.isFlagged(it.address, now) && !ignored.value.contains(it.address) }.mapTo(HashSet()) { it.address }
        // The device collection: cheap in-memory sampling here, batched writes in the collector.
        for (d in all) collector.onAdvert(d.address, d.name, d.rssi, d.manufacturerHex, d.serviceUuids)
    }

    fun setSortMode(mode: NearbySortMode) {
        _sortMode.value = mode
        if (!_paused.value) refresh()
    }

    /** Scanner list as one small line per device. Stored in settings so it survives a restart. */
    val singleLine: StateFlow<Boolean> =
        settingsRepository.settings.map { it.singleLineList }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setSingleLine(value: Boolean) {
        viewModelScope.launch { settingsRepository.setSingleLineList(value) }
    }

    fun setGroupApple(value: Boolean) {
        _groupApple.value = value
        if (!_paused.value) refresh()
    }

    fun setHideUnnamed(value: Boolean) {
        _hideUnnamed.value = value
        if (!_paused.value) refresh()
    }

    /** Pause stops the scan and freezes the list; resume scans again. Scanning is otherwise always on while the app is open. */
    fun setPaused(value: Boolean) {
        _paused.value = value
        if (value) scanner.stop() else {
            scanner.start()
            refresh()
        }
    }

    /** Called whenever the screen becomes visible. */
    fun onResume() {
        if (!_paused.value) scanner.start()
    }

    /** Best guess for what the device is, from the bundled database. Cached; cheap to call per row. */
    fun identify(device: NearbyDevice): DeviceIdentity =
        identifier.identify(adOf(device))

    /** Closest matches in the bundled database, for the "What's this device?" box. */
    fun suggest(device: NearbyDevice): List<io.github.tonyispht.devicealert.core.devicedb.DeviceSuggestion> =
        identifier.suggest(adOf(device))

    val databaseInfo: Map<String, String> get() = identifier.meta

    /** Every device in range right now with its database title, for finding an Apple device again after its address changes. */
    fun followCandidates(): List<FollowDevice.Candidate> =
        scanner.devices.value.map { FollowDevice.Candidate(it.address, it.rssi, it.firstSeenMillis, identify(it).title) }

    /** The database title and whether the vendor is Apple, for a device. */
    fun identityOf(device: NearbyDevice): Pair<String?, Boolean> =
        identify(device).let { it.title to (it.vendor?.contains("Apple", ignoreCase = true) == true) }

    /** Every reading for one device, not throttled. Used by the locate screen. */
    /** The device if the scan sees it right now, else null. */
    fun nearbyNow(address: String): NearbyDevice? = scanner.devices.value.firstOrNull { it.address == address }?.let { withResolved(it) }

    fun live(address: String): Flow<NearbyDevice?> = scanner.devices.map { list -> list.firstOrNull { it.address == address }?.let { withResolved(it) } }

    /** Saves [text] as the name for this device's address, or for its advertised name. Blank clears it. */
    fun nameDevice(device: NearbyDevice, byAddress: Boolean, text: String) {
        val key = if (byAddress) device.address else device.name ?: return
        viewModelScope.launch { deviceNames.set(byAddress, key, text) }
    }

    fun clearName(entry: DeviceName) {
        viewModelScope.launch { deviceNames.set(entry.byAddress, entry.key, "") }
    }

    fun removeEntry(id: Long) {
        viewModelScope.launch { watchList.delete(id) }
    }

    fun start() = scanner.start()

    fun stop() = scanner.stop()

    fun rescan() {
        knownAddresses.clear()
        scanner.stop()
        scanner.clear()
        _devices.value = emptyList()
        _linked.value = emptyMap()
        lastGroups = emptyMap()
        trackerWatch.clear()
        if (!_paused.value) scanner.start()
    }

    private companion object {
        const val ESTABLISHED_ROWS = 20
        const val SENSOR_ALERT_COOLDOWN_MILLIS = 10 * 60_000L
    }

    override fun onCleared() {
        collector.flushSoon()
        scanner.stop()
    }
}
