package io.github.tonyispht.devicealert.ui.update

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tonyispht.devicealert.AppContainer
import io.github.tonyispht.devicealert.core.AppSettings
import io.github.tonyispht.devicealert.update.UpdateChecker
import io.github.tonyispht.devicealert.update.UpdateInfo
import io.github.tonyispht.devicealert.update.UpdateInstaller
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

sealed interface UpdateUi {
    data object Idle : UpdateUi
    data object Checking : UpdateUi
    data object UpToDate : UpdateUi
    data class Available(val info: UpdateInfo) : UpdateUi
    data class Downloading(val info: UpdateInfo, val done: Long, val total: Long) : UpdateUi
    data class Handoff(val info: UpdateInfo) : UpdateUi
    data class Error(val message: String) : UpdateUi
    data object NeedsInstallPermission : UpdateUi
}

class UpdateViewModel(private val container: AppContainer, private val appContext: Context) : ViewModel() {

    val installedVersion: String =
        runCatching { appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName }.getOrNull() ?: "?"

    private val checker = UpdateChecker(installedVersion, "DeviceAlert/$installedVersion (update check)")

    val settings: StateFlow<AppSettings> =
        container.settingsRepository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    var ui by mutableStateOf<UpdateUi>(container.availableUpdate.value?.let { UpdateUi.Available(it) } ?: UpdateUi.Idle)
        private set

    private var job: Job? = null

    fun check() {
        if (ui is UpdateUi.Checking || ui is UpdateUi.Downloading) return
        ui = UpdateUi.Checking
        job = viewModelScope.launch {
            ui = try {
                val include = container.settingsRepository.settings.first().updatePrereleases
                val found = checker.check(include)
                container.settingsRepository.setLastUpdateCheck(System.currentTimeMillis())
                container.availableUpdate.value = found
                if (found == null) UpdateUi.UpToDate else UpdateUi.Available(found)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UpdateUi.Error(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun downloadAndInstall(info: UpdateInfo) {
        if (ui is UpdateUi.Downloading) return
        if (!UpdateInstaller.canInstall(appContext)) {
            ui = UpdateUi.NeedsInstallPermission
            return
        }
        container.updateMessage.value = null
        ui = UpdateUi.Downloading(info, 0, info.sizeBytes)
        job = viewModelScope.launch {
            ui = try {
                val file = File(File(appContext.cacheDir, "updates"), "DeviceAlert-${info.versionName}.apk")
                checker.download(info, file) { done, total -> ui = UpdateUi.Downloading(info, done, total) }
                UpdateInstaller.install(appContext, file)
                container.eventLog.add("update ${info.versionName} handed to the installer")
                UpdateUi.Handoff(info)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                container.eventLog.add("update download failed: ${e.javaClass.simpleName}")
                UpdateUi.Error(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun cancel() {
        job?.cancel()
        ui = container.availableUpdate.value?.let { UpdateUi.Available(it) } ?: UpdateUi.Idle
    }

    fun setAuto(value: Boolean) {
        viewModelScope.launch { container.settingsRepository.setAutoUpdateCheck(value) }
    }

    fun setPrereleases(value: Boolean) {
        viewModelScope.launch { container.settingsRepository.setUpdatePrereleases(value) }
    }
}
