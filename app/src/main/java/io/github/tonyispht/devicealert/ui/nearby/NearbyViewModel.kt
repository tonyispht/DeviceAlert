package io.github.tonyispht.devicealert.ui.nearby

import androidx.lifecycle.ViewModel
import io.github.tonyispht.devicealert.scan.NearbyDevice
import io.github.tonyispht.devicealert.scan.NearbyScanner
import io.github.tonyispht.devicealert.scan.NearbyStatus
import kotlinx.coroutines.flow.StateFlow

class NearbyViewModel(private val scanner: NearbyScanner) : ViewModel() {
    val devices: StateFlow<List<NearbyDevice>> = scanner.devices
    val status: StateFlow<NearbyStatus> = scanner.status

    fun start() = scanner.start()

    fun stop() = scanner.stop()

    fun rescan() {
        scanner.stop()
        scanner.clear()
        scanner.start()
    }

    override fun onCleared() {
        scanner.stop()
    }
}
