package io.github.tonyispht.devicealert.alert

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** What to play for one alert. A null [uri] means the default alarm sound. */
data class SoundRequest(val uri: Uri?, val durationMillis: Long, val vibrate: Boolean, val sound: Boolean = true)

enum class PlayResult {
    /** The sound played (and vibration, if requested). */
    PLAYED,

    /** Android refused audio focus. On Android 17 this is how a background audio block shows up. */
    BLOCKED,

    /** No sound could be loaded, including the default alarm. */
    FAILED,

    /** Headphones are connected but the sound could not be routed to them, so it was not played (never the speaker). */
    NO_ROUTE,
}

/**
 * Plays alert sounds one at a time, so several simultaneous detections never overlap. Uses
 * `USAGE_ALARM` audio and never changes any system volume. Silence stops the current sound and drops the
 * queue. Runs on the main thread; the scope must use the main dispatcher.
 */
class AlertPlayer(private val context: Context, private val scope: CoroutineScope) {

    private class Item(val request: SoundRequest, val onResult: (PlayResult) -> Unit)

    private val queue = ArrayDeque<Item>()
    private var runner: Job? = null

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val vibrator: Vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator

    private val alarmAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    val isPlaying: Boolean get() = runner?.isActive == true

    /** Queues a sound. [onResult] is called when its turn ends or fails, on the main thread. */
    fun submit(request: SoundRequest, onResult: (PlayResult) -> Unit = {}) {
        if (queue.size >= MAX_QUEUE) {
            onResult(PlayResult.FAILED)
            return
        }
        queue.addLast(Item(request, onResult))
        if (runner?.isActive != true) runner = scope.launch { drain() }
    }

    /** Stops the current sound and vibration and drops everything queued. */
    fun silence() {
        queue.clear()
        runner?.cancel()
        runner = null
        stopVibration()
    }

    private suspend fun drain() {
        while (queue.isNotEmpty()) {
            val item = queue.removeFirst()
            val result = playOne(item.request)
            item.onResult(result)
        }
    }

    private suspend fun playOne(request: SoundRequest): PlayResult {
        if (!request.sound) {
            // Sounds are switched off: no audio and no audio focus, only the vibration if it is on.
            if (!request.vibrate) return PlayResult.PLAYED
            try {
                startVibration()
                kotlinx.coroutines.delay(request.durationMillis)
            } finally {
                stopVibration()
            }
            return PlayResult.PLAYED
        }
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(alarmAttributes)
            .build()
        if (audioManager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_FAILED) {
            return PlayResult.BLOCKED
        }
        var player: MediaPlayer? = null
        var callback: AudioDeviceCallback? = null
        try {
            // Headphones connected: the sound goes only to them, never the phone speaker.
            val headphones = SoundSupport.headphoneOutput(audioManager)
            val candidates = listOfNotNull(request.uri, SoundSupport.defaultAlarmUri()).distinct()
            for (uri in candidates) {
                player = prepare(uri)
                if (player != null) break
            }
            val ready = player ?: return PlayResult.FAILED
            if (headphones != null) {
                if (!ready.setPreferredDevice(headphones)) return PlayResult.NO_ROUTE
                // If the headphones are unplugged mid-alert, stop the sound instead of letting it move to the speaker.
                callback = object : AudioDeviceCallback() {
                    override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
                        if (SoundSupport.headphoneOutput(audioManager) == null) runCatching { ready.pause() }
                    }
                }
                audioManager.registerAudioDeviceCallback(callback, null)
            }
            // Plays once. The alert ends when the sound finishes, or at the alert duration if the sound is longer.
            val finished = CompletableDeferred<Unit>()
            ready.isLooping = false
            ready.setOnCompletionListener { finished.complete(Unit) }
            ready.start()
            if (request.vibrate) startVibration()
            withTimeoutOrNull(request.durationMillis) { finished.await() }
            return PlayResult.PLAYED
        } finally {
            // Also runs when Silence cancels the coroutine.
            callback?.let { audioManager.unregisterAudioDeviceCallback(it) }
            runCatching { player?.stop() }
            runCatching { player?.release() }
            stopVibration()
            audioManager.abandonAudioFocusRequest(focus)
        }
    }

    /** Prepares a player for [uri], or returns null if it cannot be loaded (missing file, lost permission). */
    private suspend fun prepare(uri: Uri): MediaPlayer? = suspendCancellableCoroutine { cont ->
        val mp = MediaPlayer()
        cont.invokeOnCancellation { runCatching { mp.release() } }
        try {
            mp.setAudioAttributes(alarmAttributes)
            mp.setDataSource(context, uri)
            mp.setOnPreparedListener { if (cont.isActive) cont.resume(mp) }
            mp.setOnErrorListener { _, _, _ ->
                runCatching { mp.release() }
                if (cont.isActive) cont.resume(null)
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            runCatching { mp.release() }
            if (cont.isActive) cont.resume(null)
        }
    }

    private fun startVibration() {
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 600, 400), 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, alarmAttributes)
        }
    }

    private fun stopVibration() = vibrator.cancel()

    private companion object {
        const val MAX_QUEUE = 5
    }
}
