package io.github.tonyispht.devicealert.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tonyispht.devicealert.core.AppSettings
import io.github.tonyispht.devicealert.core.MAX_GONE_SECONDS
import io.github.tonyispht.devicealert.core.MIN_GONE_SECONDS
import io.github.tonyispht.devicealert.core.ScanModeSetting
import io.github.tonyispht.devicealert.data.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val repository: SettingsRepository) : ViewModel() {

    val settings: StateFlow<AppSettings> =
        repository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    var goneInput by mutableStateOf<String?>(null)
        private set
    var goneError by mutableStateOf(false)
        private set

    fun setScanMode(mode: ScanModeSetting) {
        viewModelScope.launch { repository.setScanMode(mode) }
    }

    fun editGone(text: String) {
        goneInput = text
        goneError = false
    }

    fun applyGone() {
        val value = goneInput?.trim()?.toIntOrNull()
        if (value == null || value !in MIN_GONE_SECONDS..MAX_GONE_SECONDS) {
            goneError = true
            return
        }
        viewModelScope.launch { repository.setGoneSeconds(value) }
        goneInput = null
    }
}
