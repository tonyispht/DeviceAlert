package io.github.tonyispht.devicealert.flash

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** Builds the intents that show [FlashActivity] and reports which of the two optional permissions are granted. */
object FlashLauncher {
    const val EXTRA_LABEL = "io.github.tonyispht.devicealert.extra.FLASH_LABEL"
    const val EXTRA_SECONDS = "io.github.tonyispht.devicealert.extra.FLASH_SECONDS"

    fun intent(context: Context, label: String, seconds: Int): Intent =
        Intent(context, FlashActivity::class.java)
            .putExtra(EXTRA_LABEL, label)
            .putExtra(EXTRA_SECONDS, seconds)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_USER_ACTION)

    fun pendingIntent(context: Context, label: String, seconds: Int): PendingIntent =
        PendingIntent.getActivity(context, 77, intent(context, label, seconds), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Lets the notification wake the screen and show the flash over the lock screen. */
    fun fullScreenAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    /** Lets the service open the flash directly, also while the phone is in use. */
    fun overlayAllowed(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun fullScreenSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))

    fun overlaySettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))

    /** Direct start. Only allowed from the background when the overlay permission is granted. */
    fun startDirect(context: Context, label: String, seconds: Int) {
        if (!overlayAllowed(context)) return
        runCatching { context.startActivity(intent(context, label, seconds)) }
    }
}
