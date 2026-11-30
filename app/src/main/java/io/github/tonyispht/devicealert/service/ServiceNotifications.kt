package io.github.tonyispht.devicealert.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.tonyispht.devicealert.MainActivity
import io.github.tonyispht.devicealert.R
import java.text.DateFormat
import java.util.Date

/** Builds and posts the ongoing monitoring notification and one-off problem notices. */
class ServiceNotifications(private val context: Context) {

    private val manager: NotificationManager = context.getSystemService(NotificationManager::class.java)

    fun ensureChannels() {
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_MONITORING,
                context.getString(R.string.channel_monitoring_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = context.getString(R.string.channel_monitoring_description) },
        )
    }

    fun buildMonitoring(snapshot: MonitoringSnapshot): Notification {
        val status = context.getString(statusLabelRes(snapshot.scanner))
        val count = context.resources.getQuantityString(
            R.plurals.notification_entry_count, snapshot.enabledEntryCount, snapshot.enabledEntryCount,
        )
        val last = snapshot.lastDetection?.let {
            context.getString(
                R.string.notification_last_detection,
                it.label,
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it.wallTimeMillis)),
            )
        } ?: context.getString(R.string.notification_no_detection)
        return NotificationCompat.Builder(context, CHANNEL_MONITORING)
            .setSmallIcon(R.drawable.ic_stat_monitoring)
            .setContentTitle(context.getString(R.string.notification_monitoring_title))
            .setContentText("$status · $count")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$status\n$count\n$last"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent())
            .addAction(0, context.getString(R.string.action_stop), stopIntent())
            .build()
    }

    /** Shown when monitoring could not (re)start on its own, for example after the system restarted the service. */
    fun postProblem(text: String) {
        if (!canPost()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_MONITORING)
            .setSmallIcon(R.drawable.ic_stat_monitoring)
            .setContentTitle(context.getString(R.string.notification_problem_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()
        manager.notify(ID_PROBLEM, notification)
    }

    fun clearProblem() = manager.cancel(ID_PROBLEM)

    fun update(snapshot: MonitoringSnapshot) {
        if (canPost()) manager.notify(ID_MONITORING, buildMonitoring(snapshot))
    }

    /** True when notifications are allowed. Works on Android 12 (no runtime permission) and 13+. */
    private fun canPost() = NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun stopIntent(): PendingIntent = PendingIntent.getService(
        context, 1, MonitoringService.stopIntent(context),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL_MONITORING = "monitoring"
        const val ID_MONITORING = 1
        const val ID_PROBLEM = 2

        fun statusLabelRes(status: ScannerStatus): Int = when (status) {
            ScannerStatus.STOPPED -> R.string.status_stopped
            ScannerStatus.SCANNING_FILTERED -> R.string.status_scanning_filtered
            ScannerStatus.SCANNING_BROAD -> R.string.status_scanning_broad
            ScannerStatus.NO_ENTRIES -> R.string.status_no_entries
            ScannerStatus.WAITING_FOR_SCREEN_ON -> R.string.status_waiting_screen
            ScannerStatus.BLUETOOTH_OFF -> R.string.status_bluetooth_off
            ScannerStatus.PERMISSION_MISSING -> R.string.status_permission_missing
            ScannerStatus.LOCATION_OFF -> R.string.status_location_off
            ScannerStatus.RATE_LIMITED -> R.string.status_rate_limited
            ScannerStatus.RETRYING -> R.string.status_retrying
            ScannerStatus.HARDWARE_LIMIT -> R.string.status_hardware_limit
        }
    }
}
