package io.github.tonyispht.devicealert.alert

import android.app.NotificationManager
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import io.github.tonyispht.devicealert.R

/** Helpers about the alert sound and the conditions that can silence it. */
object SoundSupport {

    /** The built-in cricket chirp, bundled in the app. This is the default alert sound. */
    fun defaultAlarmUri(context: Context): Uri =
        Uri.parse("android.resource://${context.packageName}/${R.raw.cricket_chirp}")

    /** The phone's own alarm sound, used only if the bundled sound or the chosen one cannot be played. */
    fun systemAlarmUri(): Uri? =
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

    private val HEADPHONE_TYPES = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_HEARING_AID,
    )

    /** True for output device types that count as headphones (not the speaker, earpiece or a car/HDMI sink). */
    fun isHeadphoneType(type: Int): Boolean = type in HEADPHONE_TYPES

    /** The connected headphone output, or null if the sound would go to the phone speaker. */
    fun headphoneOutput(audioManager: AudioManager): AudioDeviceInfo? =
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { isHeadphoneType(it.type) }

    /** True when the alarm volume is zero. The app never changes the volume; it only warns. */
    fun isAlarmVolumeZero(context: Context): Boolean {
        val am = context.getSystemService(AudioManager::class.java)
        return am.getStreamVolume(AudioManager.STREAM_ALARM) == 0
    }

    /** True when Do Not Disturb is limiting interruptions in any way. */
    fun isDoNotDisturbActive(context: Context): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java)
        return nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    /** Short description of a stored sound URI for display. Null selects the default alarm sound. */
    fun describe(context: Context, uriText: String?): String {
        if (uriText == null) return context.getString(R.string.sound_default)
        val uri = runCatching { Uri.parse(uriText) }.getOrNull() ?: return context.getString(R.string.sound_default)
        return runCatching {
            if (uri.scheme == "content" && uri.authority?.startsWith("media") != true && uri.authority != "settings") {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            } else {
                RingtoneManager.getRingtone(context, uri)?.getTitle(context)
            }
        }.getOrNull() ?: context.getString(R.string.sound_unknown)
    }
}
