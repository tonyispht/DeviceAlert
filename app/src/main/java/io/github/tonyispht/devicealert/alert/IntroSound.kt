package io.github.tonyispht.devicealert.alert

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import io.github.tonyispht.devicealert.R

/** Plays the short start-up sound once each time the app process starts. Never plays when alert sounds are switched off. */
object IntroSound {
    private var played = false

    fun playOnce(context: Context, enabled: Boolean) {
        if (played) return
        played = true
        if (!enabled) return
        runCatching {
            val player = MediaPlayer()
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            context.resources.openRawResourceFd(R.raw.intro_sound).use { player.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            player.setOnCompletionListener { it.release() }
            player.setOnErrorListener { mp, _, _ -> mp.release(); true }
            player.setOnPreparedListener { it.start() }
            player.prepareAsync()
        }
    }
}
