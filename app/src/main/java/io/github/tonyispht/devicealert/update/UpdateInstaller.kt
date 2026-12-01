package io.github.tonyispht.devicealert.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.R
import java.io.File

/**
 * Hands a downloaded APK to Android's package installer. Android always asks the user to confirm an install of an
 * app from outside the store, so an update is never fully silent. Android also refuses it unless the new APK is
 * signed with the same key as the installed app.
 */
object UpdateInstaller {

    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Opens the system screen where the user allows this app to install updates. */
    fun allowInstallsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("update.apk", 0, apk.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val intent = Intent(context, UpdateInstallReceiver::class.java).setPackage(context.packageName)
            val pending = PendingIntent.getBroadcast(
                context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pending.intentSender)
        }
    }

    const val CHANNEL = "updates"
    const val NOTIFICATION_ID = 40

    fun ensureChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.channel_updates_name), NotificationManager.IMPORTANCE_DEFAULT),
        )
    }
}

/** Receives the installer's progress. When Android needs the user's confirmation it opens that screen. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as DeviceAlertApp).container
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                } ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                container.updateMessage.value = context.getString(R.string.update_confirm_waiting)
                // Android may block opening the screen from the background, so also offer it as a notification.
                runCatching { context.startActivity(confirm) }
                UpdateInstaller.ensureChannel(context)
                val tap = PendingIntent.getActivity(context, 0, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val n = NotificationCompat.Builder(context, UpdateInstaller.CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_monitoring)
                    .setContentTitle(context.getString(R.string.update_notification_title))
                    .setContentText(context.getString(R.string.update_notification_text))
                    .setContentIntent(tap)
                    .setAutoCancel(true)
                    .build()
                if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                    runCatching { NotificationManagerCompat.from(context).notify(UpdateInstaller.NOTIFICATION_ID, n) }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                NotificationManagerCompat.from(context).cancel(UpdateInstaller.NOTIFICATION_ID)
                container.updateMessage.value = null
            }
            else -> {
                NotificationManagerCompat.from(context).cancel(UpdateInstaller.NOTIFICATION_ID)
                val reason = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                container.updateMessage.value = context.getString(R.string.update_install_failed, reason)
            }
        }
    }
}
