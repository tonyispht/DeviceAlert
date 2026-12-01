package io.github.tonyispht.devicealert.ui.nearby

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import io.github.tonyispht.devicealert.core.ClickWav
import java.io.File
import kotlin.random.Random

/** Plays the Geiger click through the media stream (so headphones work as usual). The click is generated, not a recording. */
class GeigerSound(context: Context) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(10)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
    private var soundId = 0
    @Volatile private var ready = false

    init {
        val file = File(context.cacheDir, "geiger_click.wav")
        runCatching { file.writeBytes(ClickWav.bytes()) }
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0 && id == soundId) ready = true }
        soundId = pool.load(file.path, 1)
    }

    fun click(strength: Float) {
        if (!ready) return
        val volume = 0.45f + 0.55f * strength
        pool.play(soundId, volume, volume, 1, 0, 0.92f + Random.nextFloat() * 0.2f)
    }

    fun release() = pool.release()
}
