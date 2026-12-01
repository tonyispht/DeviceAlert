package io.github.tonyispht.devicealert.ui.nearby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tonyispht.devicealert.core.NearbyOrder
import io.github.tonyispht.devicealert.scan.NearbyDevice
import io.github.tonyispht.devicealert.scan.NearbyScanner
import io.github.tonyispht.devicealert.scan.NearbyStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class NearbyViewModel(private val scanner: NearbyScanner) : ViewModel() {
    private val _devices = MutableStateFlow<List<NearbyDevice>>(emptyList())

    /** The list the screen shows: refreshed at most every 1.5 s and in a stable order, so rows hold still. */
    val devices: StateFlow<List<NearbyDevice>> = _devices
    val status: StateFlow<NearbyStatus> = scanner.status

    init {
        viewModelScope.launch {
            while (true) {
                _devices.value = NearbyOrder.merge(_devices.value, scanner.devices.value, { it.address }, { it.rssi })
                // Show the first results quickly, then settle to the slower pace.
                delay(if (_devices.value.isEmpty()) 300L else NearbyOrder.REFRESH_MILLIS)
            }
        }
    }

    fun start() = scanner.start()

    fun stop() = scanner.stop()

    fun rescan() {
        scanner.stop()
        scanner.clear()
        _devices.value = emptyList()
        scanner.start()
    }

    override fun onCleared() {
        scanner.stop()
    }
}
