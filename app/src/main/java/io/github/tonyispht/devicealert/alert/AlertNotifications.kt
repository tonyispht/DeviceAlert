package io.github.tonyispht.devicealert.alert

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.tonyispht.devicealert.MainActivity
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.AlertAction
import io.github.tonyispht.devicealert.core.AlertActionPlan
import io.github.tonyispht.devicealert.core.AlertKind
import io.github.tonyispht.devicealert.core.Detection
import io.github.tonyispht.devicealert.flash.FlashLauncher
import java.text.DateFormat
import java.util.Date

/**
 * Detection alert notifications. Two high-priority channels exist so a sound never plays twice:
 * - [CHANNEL_SILENT]: heads-up but no sound. Used when the app plays the alarm itself.
 * - [CHANNEL_SOUND]: alarm-audio channel with sound and vibration. Used only when the app's own audio was
 *   blocked or could not play, so the system plays the sound instead.
 * Tapping the notification opens details. When the screen flash is on, the first post also carries a full-screen
 * intent for the red border flash (wakes the screen, shows over the lock screen).
 */
class AlertNotifications(private val context: Context) {

    private val manager = NotificationManagerCompat.from(context)

    fun ensureChannels() {
        val system = context.getSystemService(NotificationManager::class.java)
        system.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SILENT,
                context.getString(R.string.channel_alerts_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.channel_alerts_description)
                setSound(null, null)
                enableVibration(false)
            },
        )
        // The first builds used the system alarm sound on this channel; a channel's sound cannot change, so it was replaced.
        system.deleteNotificationChannel("alerts_sound")
        system.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SOUND,
                context.getString(R.string.channel_alerts_sound_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.channel_alerts_sound_description)
                // A channel's sound is fixed once created, so this fallback always uses the phone's default alarm sound.
                setSound(
                    SoundSupport.defaultAlarmUri(),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 400, 600)
            },
        )
    }

    /** Posts (or replaces) the alert for [detection]. [historyId] lets the tap open the stored record. */
    fun post(detection: Detection, historyId: Long, wallTimeMillis: Long, withChannelSound: Boolean, alarmVolumeZero: Boolean, flashSeconds: Int = 0) {
        if (!manager.areNotificationsEnabled()) return
        val id = notificationId(detection.address)
        val name = detection.advertisedName ?: context.getString(R.string.home_unnamed)
        val time = DateFormat.getTimeInstance(DateFormat.MEDIUM).format(Date(wallTimeMillis))
        // Watch-list alerts name the device; the others say why, which is more use than an internal key.
        val summary = if (detection.kind == AlertKind.WATCH || detection.kind == AlertKind.WIFI || detection.why.isEmpty()) {
            context.getString(R.string.alert_summary, name, detection.address, detection.rssi, time)
        } else {
            detection.why.first() + " · " + time
        }
        val big = if (alarmVolumeZero) summary + "\n" + context.getString(R.string.alert_volume_zero) else summary

        val open = PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_DETECTION_ID, historyId)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(
            context,
            if (withChannelSound) CHANNEL_SOUND else CHANNEL_SILENT,
        )
            .setSmallIcon(R.drawable.ic_stat_monitoring)
            .setContentTitle(context.getString(R.string.alert_title, detection.entry.label))
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(big))
            .setWhen(wallTimeMillis)
            .setShowWhen(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, context.getString(R.string.alert_action_silence), actionIntent(AlertActionReceiver.ACTION_SILENCE, detection.address, id, 0))
            .addAction(0, context.getString(R.string.alert_action_snooze), actionIntent(AlertActionReceiver.ACTION_SNOOZE, detection.address, id, 1))
        val choice = AlertActionPlan.forNotification(detection.kind, detection.entry.id, detection.keys)
        if (choice != null && historyId > 0) {
            val intent = if (choice == AlertAction.LOCATE) {
                PendingIntent.getActivity(
                    context,
                    id,
                    Intent(context, MainActivity::class.java)
                        .setAction(MainActivity.ACTION_LOCATE) // keeps it apart from the tap-to-open intent
                        .putExtra(MainActivity.EXTRA_LOCATE, detection.keys.first())
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            } else {
                PendingIntent.getBroadcast(
                    context,
                    id,
                    Intent(context, AlertActionReceiver::class.java)
                        .setAction(AlertActionReceiver.ACTION_CHOICE)
                        .putExtra(AlertActionReceiver.EXTRA_HISTORY_ID, historyId)
                        .putExtra(AlertActionReceiver.EXTRA_CHOICE, choice.name),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            }
            builder.addAction(0, choice.label, intent)
        }
        // Wakes the screen and shows the red flash over the lock screen. Needs the full-screen permission (Settings).
        if (flashSeconds > 0 && FlashLauncher.fullScreenAllowed(context)) {
            builder.setFullScreenIntent(FlashLauncher.pendingIntent(context, detection.entry.label, flashSeconds), true)
        }
        val notification = builder.build()
        try {
            manager.notify(id, notification)
        } catch (e: SecurityException) {
            // Notification permission revoked between the check and the post; the sound path still ran.
        }
    }

    fun cancel(address: String) = manager.cancel(notificationId(address))

    private fun actionIntent(action: String, address: String, notificationId: Int, slot: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            notificationId * 2 + slot,
            Intent(context, AlertActionReceiver::class.java)
                .setAction(action)
                .putExtra(AlertActionReceiver.EXTRA_ADDRESS, address),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    companion object {
        const val CHANNEL_SILENT = "alerts"
        const val CHANNEL_SOUND = "alerts_sound_v2"
        const val EXTRA_DETECTION_ID = "io.github.tonyispht.devicealert.extra.DETECTION_ID"

        /** One notification per device, in a range that never collides with the service notifications (1, 2). */
        fun notificationId(address: String): Int = 1_000 + (address.hashCode() and 0x0FFFFFFF) % 1_000_000
    }
}
