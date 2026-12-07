package io.github.tonyispht.devicealert.alert

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.core.AlertAction
import kotlinx.coroutines.launch

/** Handles the buttons on an alert notification. Not exported. */
class AlertActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as DeviceAlertApp).container
        val coordinator = container.alertCoordinator
        when (intent.action) {
            ACTION_SILENCE -> coordinator.silence()
            ACTION_SNOOZE -> {
                val address = intent.getStringExtra(EXTRA_ADDRESS) ?: return
                val pending = goAsync()
                coordinator.snooze(address) { pending.finish() }
            }
            ACTION_CHOICE -> {
                val id = intent.getLongExtra(EXTRA_HISTORY_ID, 0L)
                val choice = AlertAction.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_CHOICE) } ?: return
                val pending = goAsync()
                container.mainScope.launch {
                    try {
                        container.historyRepository.get(id)?.let { AlertActions.perform(container, it, choice) }
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_SILENCE = "io.github.tonyispht.devicealert.action.SILENCE"
        const val ACTION_SNOOZE = "io.github.tonyispht.devicealert.action.SNOOZE"
        const val ACTION_CHOICE = "io.github.tonyispht.devicealert.action.CHOICE"
        const val EXTRA_ADDRESS = "io.github.tonyispht.devicealert.extra.ADDRESS"
        const val EXTRA_HISTORY_ID = "io.github.tonyispht.devicealert.extra.HISTORY_ID"
        const val EXTRA_CHOICE = "io.github.tonyispht.devicealert.extra.CHOICE"
    }
}
