package io.github.tonyispht.devicealert.ui.nearby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tonyispht.devicealert.core.AppleGrouping
import io.github.tonyispht.devicealert.core.NearbyOrder
import io.github.tonyispht.devicealert.core.NearbySortMode
import io.github.tonyispht.devicealert.core.WatchEntry
import io.github.tonyispht.devicealert.core.devicedb.AdvertisementInfo
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentifier
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentity
import io.github.tonyispht.devicealert.core.DeviceName
import io.github.tonyispht.devicealert.core.DeviceNames
import io.github.tonyispht.devicealert.data.DeviceNameRepository
import io.github.tonyispht.devicealert.data.WatchListRepository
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
) : ViewModel() {
    private val _devices = MutableStateFlow<List<NearbyDevice>>(emptyList())

    /** The list the screen shows: refreshed at most every 1.5 s, so rows hold still long enough to tap. */
    val devices: StateFlow<List<NearbyDevice>> = _devices
    val status: StateFlow<NearbyStatus> = scanner.status

    private val _sortMode = MutableStateFlow(NearbySortMode.SIGNAL)
    val sortMode: StateFlow<NearbySortMode> = _sortMode

    private val _hideUnnamed = MutableStateFlow(false)
    val hideUnnamed: StateFlow<Boolean> = _hideUnnamed

    private val _groupApple = MutableStateFlow(true)
    val groupApple: StateFlow<Boolean> = _groupApple

    private val _linked = MutableStateFlow<Map<String, List<NearbyDevice>>>(emptyMap())

    /** For each shown row, the other rows it is probably the same Apple device as. A guess. */
    val linked: StateFlow<Map<String, List<NearbyDevice>>> = _linked

    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = _paused

    val entries: StateFlow<List<WatchEntry>> =
        watchList.entries.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Names the user gave to devices (by address or by advertised name). */
    val names: StateFlow<DeviceNames> =
        deviceNames.names.stateIn(viewModelScope, SharingStarted.Eagerly, DeviceNames())

    init {
        viewModelScope.launch {
            while (true) {
                if (!_paused.value) refresh()
                // Show the first results quickly, then settle to the slower pace.
                delay(if (_devices.value.isEmpty()) 300L else NearbyOrder.REFRESH_MILLIS)
            }
        }
    }

    private fun refresh() {
        val known = names.value
        fun shownName(d: NearbyDevice) = known.find(d.address, d.name)?.name ?: d.name
        var visible = scanner.devices.value.filter { !_hideUnnamed.value || !shownName(it).isNullOrBlank() }
        if (_groupApple.value) {
            val groups = AppleGrouping.group(visible) { identify(it).title }
            val hidden = groups.values.flatten().mapTo(HashSet()) { it.address }
            visible = visible.filter { it.address !in hidden }
            _linked.value = groups
        } else {
            _linked.value = emptyMap()
        }
        _devices.value = NearbyOrder.sort(
            visible, _sortMode.value, { it.rssi }, { it.firstSeenMillis }, { shownName(it) }, { it.address },
        )
    }

    fun setSortMode(mode: NearbySortMode) {
        _sortMode.value = mode
        if (!_paused.value) refresh()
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
        identifier.identify(AdvertisementInfo(device.address, device.name, device.manufacturerHex, device.serviceUuids))

    val databaseInfo: Map<String, String> get() = identifier.meta

    /** Every reading for one device, not throttled. Used by the locate screen. */
    fun live(address: String): Flow<NearbyDevice?> = scanner.devices.map { list -> list.firstOrNull { it.address == address } }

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
        scanner.stop()
        scanner.clear()
        _devices.value = emptyList()
        _linked.value = emptyMap()
        if (!_paused.value) scanner.start()
    }

    override fun onCleared() {
        scanner.stop()
    }
}
