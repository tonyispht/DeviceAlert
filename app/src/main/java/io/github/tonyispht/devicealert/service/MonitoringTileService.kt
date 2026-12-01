package io.github.tonyispht.devicealert.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.MainActivity
import io.github.tonyispht.devicealert.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Quick Settings tile that starts and stops monitoring. If Android refuses to start it from here, the app opens instead. */
class MonitoringTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    private val container get() = (application as DeviceAlertApp).container

    override fun onStartListening() {
        job?.cancel()
        job = scope.launch { container.monitoringState.snapshot.collect { render(it.serviceRunning) } }
    }

    override fun onStopListening() {
        job?.cancel()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        val running = container.monitoringState.snapshot.value.serviceRunning
        if (running) {
            container.appScope.launch { container.settingsRepository.setMonitoringDesired(false) }
            MonitoringService.stop(this)
        } else {
            container.appScope.launch { container.settingsRepository.setMonitoringDesired(true) }
            if (!MonitoringService.start(this)) openApp()
        }
    }

    private fun render(running: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        tile.subtitle = getString(if (running) R.string.tile_on else R.string.tile_off)
        tile.updateTile()
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}
