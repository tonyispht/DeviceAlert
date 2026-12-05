package io.github.tonyispht.devicealert.ui.vehicles

import androidx.lifecycle.ViewModel
import io.github.tonyispht.devicealert.core.Clock
import io.github.tonyispht.devicealert.core.WifiNetwork
import io.github.tonyispht.devicealert.core.WifiNetworkBook
import io.github.tonyispht.devicealert.scan.WifiScanProblem
import io.github.tonyispht.devicealert.scan.WifiScanner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Runs the Wi-Fi scan while the Cars screen is visible and keeps the list of networks heard recently. */
class VehiclesViewModel(
    private val scanner: WifiScanner,
    clock: Clock,
    vendorOf: (String) -> String?,
    /** Called with the vehicle networks of each scan, to log them in the collection. */
    private val onVehicles: (List<WifiNetwork>) -> Unit = {},
) : ViewModel() {
    private val book = WifiNetworkBook(clock, vendorOf)

    private val _networks = MutableStateFlow<List<WifiNetwork>>(emptyList())
    /** Every network heard in the last few minutes, vehicles first. */
    val networks: StateFlow<List<WifiNetwork>> = _networks.asStateFlow()

    private val _problem = MutableStateFlow<WifiScanProblem?>(null)
    val problem: StateFlow<WifiScanProblem?> = _problem.asStateFlow()

    private val _lastUpdate = MutableStateFlow(0L)
    /** Wall-clock time of the last set of results, 0 before the first. */
    val lastUpdate: StateFlow<Long> = _lastUpdate.asStateFlow()

    private var running = false

    /** Called when the screen is shown, and again after the user fixed a permission or setting. */
    fun onResume() {
        val p = scanner.problem()
        _problem.value = p
        if (p != null) {
            stop()
            return
        }
        if (running) return
        running = true
        scanner.start { sightings ->
            val list = book.update(sightings)
            _networks.value = list
            val heard = sightings.mapTo(HashSet()) { it.bssid.uppercase() }
            onVehicles(list.filter { it.match != null && it.bssid in heard })
            _lastUpdate.value = System.currentTimeMillis()
            _problem.value = scanner.problem()
        }
    }

    fun stop() {
        running = false
        scanner.stop()
    }

    /** Forgets the list; it fills again from the next scan. */
    fun clear() {
        book.clear()
        _networks.value = emptyList()
    }

    override fun onCleared() {
        stop()
    }
}
