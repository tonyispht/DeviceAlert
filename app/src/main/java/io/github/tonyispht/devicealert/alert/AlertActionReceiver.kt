package io.github.tonyispht.devicealert.alert

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.tonyispht.devicealert.DeviceAlertApp

/** Handles the Silence and Snooze buttons on an alert notification. Not exported. */
class AlertActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val coordinator = (context.applicationContext as DeviceAlertApp).container.alertCoordinator
        when (intent.action) {
            ACTION_SILENCE -> coordinator.silence()
            ACTION_SNOOZE -> {
                val address = intent.getStringExtra(EXTRA_ADDRESS) ?: return
                val pending = goAsync()
                coordinator.snooze(address) { pending.finish() }
            }
        }
    }

    companion object {
        const val ACTION_SILENCE = "io.github.tonyispht.devicealert.action.SILENCE"
        const val ACTION_SNOOZE = "io.github.tonyispht.devicealert.action.SNOOZE"
        const val EXTRA_ADDRESS = "io.github.tonyispht.devicealert.extra.ADDRESS"
    }
}
