package io.github.tonyispht.devicealert.alert

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import io.github.tonyispht.devicealert.core.Detection
import io.github.tonyispht.devicealert.core.SnoozeBook
import io.github.tonyispht.devicealert.data.HistoryRepository
import io.github.tonyispht.devicealert.data.SettingsRepository
import io.github.tonyispht.devicealert.service.MonitoringState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Turns a detection into an alert: history row, notification, sound and vibration.
 *
 * Sound and notification never double up. The app plays the alarm itself and posts a silent notification.
 * Only if its own audio is blocked (for example by the Android 17 background audio rule) or cannot play does
 * the notification get re-posted on the alarm-sound channel so the system plays the sound instead.
 */
class AlertCoordinator(
    private val context: Context,
    private val scope: CoroutineScope,
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
    private val player: AlertPlayer,
    private val notifications: AlertNotifications,
    private val snoozes: SnoozeBook,
    private val state: MonitoringState,
    private val wallClock: () -> Long = System::currentTimeMillis,
) {
    init {
        notifications.ensureChannels()
    }

    fun onDetection(detection: Detection) {
        scope.launch {
            if (snoozes.isSnoozed(detection.address)) return@launch
            val s = settings.settings.first()
            val now = wallClock()
            val historyId = runCatching { history.add(detection, now) }.getOrDefault(0L)
            val volumeZero = SoundSupport.isAlarmVolumeZero(context)
            val flashSeconds = if (s.screenFlash) io.github.tonyispht.devicealert.flash.FlashSpec.seconds(s.alertSeconds) else 0
            notifications.post(detection, historyId, now, withChannelSound = false, alarmVolumeZero = volumeZero, flashSeconds = flashSeconds)
            if (flashSeconds > 0) {
                io.github.tonyispht.devicealert.flash.FlashLauncher.startDirect(context, detection.entry.label, flashSeconds)
            }

            val uri = (detection.entry.soundUri ?: s.soundUri)?.let { runCatching { Uri.parse(it) }.getOrNull() }
            player.submit(SoundRequest(uri, s.alertSeconds * 1000L, s.vibrate, s.soundEnabled)) { result ->
                if (result != PlayResult.PLAYED) {
                    // With headphones connected the notification sound would come out of the speaker, so skip it.
                    val headphones = SoundSupport.headphoneOutput(context.getSystemService(AudioManager::class.java)) != null
                    state.update {
                        it.copy(
                            lastError = when {
                                result == PlayResult.NO_ROUTE -> "Could not route the alert sound to the headphones; no sound played"
                                headphones -> "Alarm audio blocked or failed with headphones connected; no sound played"
                                result == PlayResult.BLOCKED -> "Alarm audio blocked by Android; used the notification sound instead"
                                else -> "Alarm sound could not be played; used the notification sound instead"
                            },
                        )
                    }
                    if (!headphones) {
                        // Re-post on the sound channel so the system plays it. Cancel first so it alerts again.
                        notifications.cancel(detection.address)
                        notifications.post(detection, historyId, now, withChannelSound = true, alarmVolumeZero = volumeZero)
                    }
                }
            }
        }
    }

    /** Writes a quiet match to History without a notification or sound. */
    fun record(detection: Detection) {
        scope.launch { runCatching { history.add(detection, wallClock()) } }
    }

    /** Silences and removes the notification for [address]. */
    fun dismiss(address: String) {
        player.silence()
        notifications.cancel(address)
    }

    /** Stops the sound and drops queued sounds for all devices. */
    fun silence() = player.silence()

    /** Silences, snoozes [address] for the configured time and removes its notification. */
    fun snooze(address: String, done: () -> Unit = {}) {
        scope.launch {
            val minutes = settings.settings.first().snoozeMinutes
            snoozes.snooze(address, minutes * 60_000L)
            player.silence()
            notifications.cancel(address)
            done()
        }
    }

    /** Plays the configured sound once, for the Settings "Test" button. */
    fun test(soundUri: String?, onResult: (PlayResult) -> Unit) {
        scope.launch {
            val s = settings.settings.first()
            val uri = (soundUri ?: s.soundUri)?.let { runCatching { Uri.parse(it) }.getOrNull() }
            player.submit(SoundRequest(uri, s.alertSeconds * 1000L, s.vibrate, s.soundEnabled), onResult)
        }
    }
}
