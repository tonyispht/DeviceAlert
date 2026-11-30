package io.github.tonyispht.devicealert.permissions

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.tonyispht.devicealert.alert.SoundSupport
import io.github.tonyispht.devicealert.core.ReadinessId
import io.github.tonyispht.devicealert.core.ReadinessItem
import io.github.tonyispht.devicealert.scan.ScanSupport

/** Reads the current permission and system state into a readiness checklist. */
class ReadinessChecker(private val context: Context) {

    fun check(enabledEntryCount: Int): List<ReadinessItem> = listOf(
        ReadinessItem(ReadinessId.WATCH_LIST, enabledEntryCount > 0, required = true),
        ReadinessItem(ReadinessId.BLUETOOTH_SCAN, ScanSupport.hasScanPermission(context), required = true),
        ReadinessItem(ReadinessId.LOCATION_PERMISSION, ScanSupport.hasFineLocation(context), required = true),
        ReadinessItem(ReadinessId.BLUETOOTH_ON, ScanSupport.isBluetoothOn(context), required = true),
        ReadinessItem(ReadinessId.LOCATION_SERVICES, ScanSupport.isLocationServicesOn(context), required = true),
        ReadinessItem(ReadinessId.BLUETOOTH_CONNECT, ScanSupport.hasConnectPermission(context), required = false),
        ReadinessItem(ReadinessId.NOTIFICATIONS, NotificationManagerCompat.from(context).areNotificationsEnabled(), required = false),
        ReadinessItem(ReadinessId.BACKGROUND_LOCATION, granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION), required = false),
        ReadinessItem(ReadinessId.BATTERY, isIgnoringBatteryOptimizations(), required = false),
        ReadinessItem(ReadinessId.ALARM_VOLUME, !SoundSupport.isAlarmVolumeZero(context), required = false),
        ReadinessItem(ReadinessId.DO_NOT_DISTURB, !SoundSupport.isDoNotDisturbActive(context), required = false),
        ReadinessItem(ReadinessId.EXACT_ALARM, context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms(), required = false),
    )

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun isIgnoringBatteryOptimizations(): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
}
