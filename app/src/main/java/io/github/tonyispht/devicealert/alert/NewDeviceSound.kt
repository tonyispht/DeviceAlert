package io.github.tonyispht.devicealert.alert

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.NewDeviceSoundKind
import io.github.tonyispht.devicealert.core.ToneWav
import java.io.File

/** Plays the short "new device found" sounds through the media stream, one shared player for the whole app. */
class NewDeviceSound private constructor(context: Context) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(3)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
    private val ids = HashMap<NewDeviceSoundKind, Int>()
    private val loaded = HashSet<Int>()
    private var currentStream = 0

    init {
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) synchronized(loaded) { loaded += id } }
        for (kind in NewDeviceSoundKind.entries) {
            ids[kind] = if (kind == NewDeviceSoundKind.WHOOSH) {
                pool.load(context, R.raw.new_device_whoosh, 1)
            } else {
                val file = File(context.cacheDir, "nd_${kind.name.lowercase()}.wav")
                runCatching { file.writeBytes(ToneWav.bytes(kind)) }
                pool.load(file.path, 1)
            }
        }
    }

    /** Plays [kind] right away. A sound that is still playing is cut off, so each new device gets its own sound immediately. */
    fun play(kind: NewDeviceSoundKind) {
        val id = ids[kind] ?: return
        if (synchronized(loaded) { id !in loaded }) return
        if (currentStream != 0) pool.stop(currentStream)
        currentStream = pool.play(id, 1f, 1f, 1, 0, 1f)
    }

    companion object {
        @Volatile private var instance: NewDeviceSound? = null
        fun get(context: Context): NewDeviceSound =
            instance ?: synchronized(this) { instance ?: NewDeviceSound(context.applicationContext).also { instance = it } }
    }
}
