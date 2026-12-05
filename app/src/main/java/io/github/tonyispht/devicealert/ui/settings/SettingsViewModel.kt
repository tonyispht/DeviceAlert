package io.github.tonyispht.devicealert.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tonyispht.devicealert.alert.AlertCoordinator
import io.github.tonyispht.devicealert.alert.PlayResult
import io.github.tonyispht.devicealert.core.AppSettings
import io.github.tonyispht.devicealert.core.MAX_ALERT_SECONDS
import io.github.tonyispht.devicealert.core.MAX_GONE_SECONDS
import io.github.tonyispht.devicealert.core.MAX_SNOOZE_MINUTES
import io.github.tonyispht.devicealert.core.MIN_ALERT_SECONDS
import io.github.tonyispht.devicealert.core.MIN_GONE_SECONDS
import io.github.tonyispht.devicealert.core.MIN_SNOOZE_MINUTES
import io.github.tonyispht.devicealert.core.ScanModeSetting
import io.github.tonyispht.devicealert.core.IgnoredDevices
import io.github.tonyispht.devicealert.data.IgnoredDeviceRepository
import io.github.tonyispht.devicealert.data.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A numeric text field with an apply step and range validation. */
class NumberField(private val range: IntRange, private val save: suspend (Int) -> Unit, private val scope: kotlinx.coroutines.CoroutineScope) {
    var input by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf(false)
        private set

    fun edit(text: String) {
        input = text
        error = false
    }

    fun apply() {
        val value = input?.trim()?.toIntOrNull()
        if (value == null || value !in range) {
            error = true
            return
        }
        scope.launch { save(value) }
        input = null
    }
}

class SettingsViewModel(
    private val repository: SettingsRepository,
    private val coordinator: AlertCoordinator,
    private val ignoredDevices: IgnoredDeviceRepository,
    private val resolvedNames: io.github.tonyispht.devicealert.data.ResolvedNameRepository,
    private val userRules: io.github.tonyispht.devicealert.data.UserRuleRepository,
    private val rulesUpdater: io.github.tonyispht.devicealert.update.RulesUpdater,
    private val seenDevices: io.github.tonyispht.devicealert.data.SeenDeviceRepository,
    private val collector: io.github.tonyispht.devicealert.data.CollectionCollector,
    private val hiddenDevices: io.github.tonyispht.devicealert.data.HiddenDeviceRepository,
) : ViewModel() {

    /** Devices in the collection. */
    val collectionCount: StateFlow<Int> =
        seenDevices.countFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun setCollectionCap(value: Int) {
        viewModelScope.launch { repository.setCollectionCap(value) }
    }

    fun setCollectionMaxAgeDays(days: Int) {
        viewModelScope.launch { repository.setCollectionMaxAgeDays(days) }
    }

    /** Deletes the whole collection with its daily history, notes and favorites. Names you typed stay. */
    fun forgetCollection() {
        collector.forgetPending()
        viewModelScope.launch { seenDevices.clear() }
    }


    /** Rules taught to the app from a device's sheet. */
    val taught: StateFlow<List<io.github.tonyispht.devicealert.core.UserRule>> =
        userRules.rules.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun removeTaught(rule: io.github.tonyispht.devicealert.core.UserRule) {
        viewModelScope.launch { userRules.remove(rule) }
    }

    /** Result line of the last "Update device rules" tap, null before the first. */
    var rulesStatus by mutableStateOf<String?>(null)
        private set
    var rulesBusy by mutableStateOf(false)
        private set

    fun updateRules() {
        if (rulesBusy) return
        rulesBusy = true
        rulesStatus = "Checking…"
        viewModelScope.launch {
            rulesStatus = when (val r = rulesUpdater.update()) {
                is io.github.tonyispht.devicealert.update.RulesUpdateResult.Updated -> "Updated to rules ${r.version} (${r.rules} rules)."
                is io.github.tonyispht.devicealert.update.RulesUpdateResult.UpToDate -> "Already up to date (rules ${r.version})."
                is io.github.tonyispht.devicealert.update.RulesUpdateResult.Failed -> r.reason
            }
            rulesBusy = false
        }
    }


    /** Forgets every name and model number the app read from devices. Names you typed yourself are kept. */
    fun forgetReadNames() {
        viewModelScope.launch {
            resolvedNames.clear()
            seenDevices.clearReadInfo()
        }
    }


    /** Devices marked "this is mine". */
    val ignored: StateFlow<IgnoredDevices> =
        ignoredDevices.ignored.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), IgnoredDevices())

    fun unignore(address: String) {
        viewModelScope.launch { ignoredDevices.remove(address) }
    }

    /** Devices ignored from the scanner list. */
    val hidden: StateFlow<IgnoredDevices> =
        hiddenDevices.hidden.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), IgnoredDevices())

    /** Hide rules by name or type. */
    val hideRules: StateFlow<io.github.tonyispht.devicealert.core.HideRules> =
        hiddenDevices.rules.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), io.github.tonyispht.devicealert.core.HideRules())

    fun addHideRule(rule: io.github.tonyispht.devicealert.core.HideRule) {
        viewModelScope.launch { hiddenDevices.addRule(rule) }
    }

    fun removeHideRule(rule: io.github.tonyispht.devicealert.core.HideRule) {
        viewModelScope.launch { hiddenDevices.removeRule(rule) }
    }

    fun unhide(address: String) {
        viewModelScope.launch { hiddenDevices.remove(address) }
    }

    fun setKeepScreenOn(value: Boolean) {
        viewModelScope.launch { repository.setKeepScreenOn(value) }
    }

    fun setSingleLineList(value: Boolean) {
        viewModelScope.launch { repository.setSingleLineList(value) }
    }

    fun setVehicleWifi(value: Boolean) {
        viewModelScope.launch { repository.setVehicleWifi(value) }
    }

    fun setTrackerScreenOff(value: Boolean) {
        viewModelScope.launch { repository.setTrackerScreenOff(value) }
    }


    val settings: StateFlow<AppSettings> =
        repository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val gone = NumberField(MIN_GONE_SECONDS..MAX_GONE_SECONDS, repository::setGoneSeconds, viewModelScope)
    val duration = NumberField(MIN_ALERT_SECONDS..MAX_ALERT_SECONDS, repository::setAlertSeconds, viewModelScope)
    val snooze = NumberField(MIN_SNOOZE_MINUTES..MAX_SNOOZE_MINUTES, repository::setSnoozeMinutes, viewModelScope)

    /** Result of the last Test alert press; null until pressed. */
    var testResult by mutableStateOf<PlayResult?>(null)
        private set

    fun setScanMode(mode: ScanModeSetting) {
        viewModelScope.launch { repository.setScanMode(mode) }
    }

    fun setSound(uri: String?) {
        viewModelScope.launch { repository.setSoundUri(uri) }
    }

    fun setClassicDiscovery(value: Boolean) {
        viewModelScope.launch { repository.setClassicDiscovery(value) }
    }

    fun setTrackerAlerts(value: Boolean) {
        viewModelScope.launch { repository.setTrackerAlerts(value) }
    }

    fun setScreenFlash(value: Boolean) {
        viewModelScope.launch { repository.setScreenFlash(value) }
    }

    fun setCategoryWatched(name: String, watched: Boolean) {
        viewModelScope.launch { repository.setCategoryWatched(name, watched) }
    }

    fun setAutoReadNames(value: Boolean) {
        viewModelScope.launch { repository.setAutoReadNames(value) }
    }

    fun setNewDeviceSound(value: Boolean) {
        viewModelScope.launch { repository.setNewDeviceSound(value) }
    }

    fun setNewDeviceSoundKind(name: String) {
        viewModelScope.launch { repository.setNewDeviceSoundKind(name) }
    }

    fun setSoundEnabled(value: Boolean) {
        viewModelScope.launch { repository.setSoundEnabled(value) }
    }

    fun setVibrate(value: Boolean) {
        viewModelScope.launch { repository.setVibrate(value) }
    }

    fun testSound() {
        testResult = null
        coordinator.test(null) { testResult = it }
    }

    fun silenceTest() = coordinator.silence()
}
