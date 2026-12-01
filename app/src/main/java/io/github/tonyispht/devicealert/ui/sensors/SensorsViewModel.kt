package io.github.tonyispht.devicealert.ui.sensors

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tonyispht.devicealert.core.DeviceNames
import io.github.tonyispht.devicealert.core.SensorKind
import io.github.tonyispht.devicealert.core.SensorOp
import io.github.tonyispht.devicealert.data.DeviceNameRepository
import io.github.tonyispht.devicealert.data.ResolvedNameRepository
import io.github.tonyispht.devicealert.data.SensorRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SensorsViewModel(
    private val sensors: SensorRepository,
    deviceNames: DeviceNameRepository,
    resolvedNames: ResolvedNameRepository,
) : ViewModel() {
    val latest = sensors.latest.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val rules = sensors.rules.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val names: StateFlow<DeviceNames> = deviceNames.names.stateIn(viewModelScope, SharingStarted.Eagerly, DeviceNames.parse(null))
    @Volatile private var resolved: Map<String, String> = emptyMap()

    init {
        viewModelScope.launch { resolved = runCatching { resolvedNames.load() }.getOrDefault(emptyMap()) }
    }

    /** The name you gave the device, else a name read from it, else its address. */
    fun nameOf(address: String): String = names.value.find(address, null)?.name ?: resolved[address] ?: address

    suspend fun series(address: String, kind: SensorKind, since: Long) = sensors.series(address, kind, since)

    fun addRule(address: String, kind: SensorKind, op: SensorOp, threshold: Double) {
        viewModelScope.launch { sensors.addRule(address, nameOf(address), kind, op, threshold) }
    }

    fun deleteRule(id: Long) { viewModelScope.launch { sensors.deleteRule(id) } }
    fun setRuleEnabled(id: Long, enabled: Boolean) { viewModelScope.launch { sensors.setRuleEnabled(id, enabled) } }
}
