package io.github.tonyispht.devicealert.ui.history

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tonyispht.devicealert.core.DeviceNames
import io.github.tonyispht.devicealert.core.SeenRecord
import io.github.tonyispht.devicealert.data.DeviceNameRepository
import io.github.tonyispht.devicealert.data.SeenDeviceRepository
import io.github.tonyispht.devicealert.data.DetectionEntity
import io.github.tonyispht.devicealert.data.HistoryRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HistoryViewModel(
    private val repository: HistoryRepository,
    private val seenDevices: SeenDeviceRepository,
    deviceNames: DeviceNameRepository,
) : ViewModel() {
    /** Devices the Home scan has seen, most recent first. Null until loaded. */
    val seen: StateFlow<List<SeenRecord>?> =
        seenDevices.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val names: StateFlow<DeviceNames> =
        deviceNames.names.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DeviceNames())

    fun clearSeen() {
        viewModelScope.launch { seenDevices.clear() }
    }

    /** Null until the first load finishes. */
    val entries: StateFlow<List<DetectionEntity>?> =
        repository.entries.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun clear() {
        viewModelScope.launch { repository.clear() }
    }
}

class DetectionDetailsViewModel(private val repository: HistoryRepository, private val id: Long) : ViewModel() {
    var detection by mutableStateOf<DetectionEntity?>(null)
        private set
    var loaded by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            detection = repository.get(id)
            loaded = true
        }
    }
}
