package io.github.tonyispht.devicealert.ui.watchlist

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tonyispht.devicealert.core.Backup
import io.github.tonyispht.devicealert.core.ImportResult
import io.github.tonyispht.devicealert.core.ValidationError
import io.github.tonyispht.devicealert.data.DeviceNameRepository
import io.github.tonyispht.devicealert.data.IgnoredDeviceRepository
import io.github.tonyispht.devicealert.core.WatchEntry
import io.github.tonyispht.devicealert.core.WatchListImport
import io.github.tonyispht.devicealert.data.WatchListRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class WatchListViewModel(
    private val repository: WatchListRepository,
    private val deviceNames: DeviceNameRepository,
    private val ignoredDevices: IgnoredDeviceRepository,
    private val resolvedNames: io.github.tonyispht.devicealert.data.ResolvedNameRepository,
    private val sensors: io.github.tonyispht.devicealert.data.SensorRepository,
    private val seenDevices: io.github.tonyispht.devicealert.data.SeenDeviceRepository,
    private val hiddenDevices: io.github.tonyispht.devicealert.data.HiddenDeviceRepository? = null,
    private val readExtras: suspend () -> io.github.tonyispht.devicealert.core.BackupExtras = { io.github.tonyispht.devicealert.core.BackupExtras() },
    private val writeExtras: suspend (io.github.tonyispht.devicealert.core.BackupExtras) -> Unit = {},
    private val canOpenSound: (String) -> Boolean = { true },
) : ViewModel() {

    /** Backup text for the share sheet: watch list, device names and the device collection together. */
    suspend fun backupText(): String {
        val entries = repository.entries.first()
        val names = deviceNames.names.first()
        val ignored = ignoredDevices.ignored.first()
        val readNames = resolvedNames.load()
        val readModels = resolvedNames.loadModels()
        val rules = sensors.rules.first()
        val collection = seenDevices.snapshot()
        val days = seenDevices.daysSnapshot()
        val hidden = hiddenDevices?.hidden?.first() ?: io.github.tonyispht.devicealert.core.IgnoredDevices()
        val hideRules = hiddenDevices?.rules?.first() ?: io.github.tonyispht.devicealert.core.HideRules()
        val extras = readExtras()
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            Backup.format(entries, names, ignored, readNames, readModels, rules, collection, days, hidden, hideRules, extras)
        }
    }

    /** Devices added to the collection by the last restore. */
    var restoredDevices by mutableStateOf(0)
        private set

    /** Names restored by the last import, shown with its summary. */
    var restoredNames by mutableStateOf(0)
        private set


    /** Null until the first load finishes. */
    val entries: StateFlow<List<WatchEntry>?> =
        repository.entries.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch { repository.setEnabled(id, enabled) }
    }

    fun delete(id: Long) {
        viewModelScope.launch { repository.delete(id) }
    }

    /** Summary of the last import, shown once. */
    var importSummary by mutableStateOf<ImportResult?>(null)
        private set

    fun import(text: String) {
        viewModelScope.launch {
            if (Backup.isBackup(text)) {
                val data = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Backup.parse(text) }
                if (data != null) {
                    val plan = Backup.plan(data, repository.entries.first())
                    // Settings first, so the collection limits from the backup apply to what is restored.
                    runCatching { writeExtras(plan.extras) }
                    restoredDevices = runCatching { seenDevices.restore(plan.collection, plan.collectionDays, System.currentTimeMillis()) }.getOrDefault(0)
                    plan.entries.forEach { e -> repository.save(e.copy(soundUri = e.soundUri?.takeIf(canOpenSound))) }
                    deviceNames.merge(plan.names)
                    ignoredDevices.merge(plan.ignored)
                    hiddenDevices?.merge(plan.hidden, plan.hideRules)
                    resolvedNames.merge(plan.readNames, plan.readModels, System.currentTimeMillis())
                    val have = sensors.rules.first()
                    plan.sensorRules.filter { r -> have.none { it.address == r.address && it.kind == r.kind && it.op == r.op && it.threshold == r.threshold } }
                        .forEach { sensors.addRule(it.address, it.deviceLabel, it.kind, it.op, it.threshold) }
                    restoredNames = plan.names.entries.size
                    importSummary = ImportResult(plan.entries, plan.duplicates, List(plan.invalid) { (it + 1) to ValidationError.VALUE_EMPTY })
                    return@launch
                }
            }
            restoredNames = 0
            restoredDevices = 0
            val result = WatchListImport.parse(text, repository.entries.first())
            result.entries.forEach { repository.save(it) }
            importSummary = result
        }
    }

    fun clearImportSummary() {
        importSummary = null
    }
}
