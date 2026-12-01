package io.github.tonyispht.devicealert.ui.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tonyispht.devicealert.AppContainer
import io.github.tonyispht.devicealert.core.AppSettings
import io.github.tonyispht.devicealert.core.Readiness
import io.github.tonyispht.devicealert.core.ReadinessItem
import io.github.tonyispht.devicealert.core.ScanPlanner
import io.github.tonyispht.devicealert.permissions.ReadinessChecker
import io.github.tonyispht.devicealert.service.MonitoringService
import io.github.tonyispht.devicealert.service.MonitoringSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val snapshot: MonitoringSnapshot = MonitoringSnapshot(),
    val settings: AppSettings = AppSettings(),
    val readiness: List<ReadinessItem> = emptyList(),
    val hardwareFilterCount: Int = 0,
    val startFailed: Boolean = false,
    val updateVersion: String? = null,
) {
    val canStart: Boolean get() = Readiness.canStart(readiness)
}

class HomeViewModel(
    private val container: AppContainer,
    private val appContext: Context,
) : ViewModel() {

    private val checker = ReadinessChecker(appContext)
    private val refresh = MutableStateFlow(0)
    private val startFailed = MutableStateFlow(false)

    private val base: kotlinx.coroutines.flow.Flow<HomeUiState> = combine(
        container.monitoringState.snapshot,
        container.settingsRepository.settings,
        container.watchListRepository.entries,
        refresh,
        startFailed,
    ) { snapshot, settings, entries, _, failed ->
        HomeUiState(
            snapshot = snapshot,
            settings = settings,
            readiness = checker.check(entries.count { it.enabled } + settings.watchedCategories.size),
            hardwareFilterCount = ScanPlanner.hardwareFilterCount(entries),
            startFailed = failed,
        )
    }

    val uiState: StateFlow<HomeUiState> = combine(base, container.availableUpdate) { state, update ->
        state.copy(updateVersion = update?.versionName)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    /** Re-reads permission and system state, for example when the screen resumes after a settings change. */
    fun refreshReadiness() = refresh.update { it + 1 }

    fun start() {
        viewModelScope.launch {
            // Record the wish first so the service can restore itself if Android restarts it.
            container.settingsRepository.setMonitoringDesired(true)
            startFailed.value = !MonitoringService.start(appContext)
        }
    }

    fun stop() {
        viewModelScope.launch {
            container.settingsRepository.setMonitoringDesired(false)
            MonitoringService.stop(appContext)
        }
    }
}
