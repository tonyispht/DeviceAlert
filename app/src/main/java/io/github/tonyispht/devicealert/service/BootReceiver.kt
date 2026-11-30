package io.github.tonyispht.devicealert.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.R
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Resumes monitoring after a reboot or an app update if the user had it on. Android may refuse a foreground
 * service start from here (Android 17 also withholds the while-in-use audio capability for boot starts), so
 * on failure the user gets a notification that opens the app. All of this is unverified until hardware tests.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reason = when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> "boot"
            Intent.ACTION_MY_PACKAGE_REPLACED -> "app update"
            else -> return
        }
        val container = (context.applicationContext as DeviceAlertApp).container
        val pending = goAsync()
        container.appScope.launch {
            try {
                val desired = container.settingsRepository.settings.first().monitoringDesired
                if (!desired) {
                    container.eventLog.add("$reason: monitoring was off, nothing to resume")
                    return@launch
                }
                val started = MonitoringService.start(context.applicationContext)
                container.eventLog.add("$reason: resume start ${if (started) "requested" else "REFUSED by Android"}")
                if (!started) {
                    ServiceNotifications(context).apply {
                        ensureChannels()
                        postProblem(context.getString(R.string.notification_problem_restart))
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
