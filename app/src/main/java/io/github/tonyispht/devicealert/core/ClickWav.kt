package io.github.tonyispht.devicealert.core

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.random.Random

/** A short noise burst that sounds like a Geiger counter click, as a 16-bit mono WAV file in memory. */
object ClickWav {
    const val SAMPLE_RATE = 22_050
    private const val SAMPLES = 280

    fun bytes(seed: Int = 7): ByteArray {
        val random = Random(seed)
        val pcm = ByteBuffer.allocate(SAMPLES * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until SAMPLES) {
            val envelope = exp(-i / 38.0)
            val noise = random.nextDouble(-1.0, 1.0)
            val value = (noise * envelope * 0.95 * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767)
            pcm.putShort(value.toShort())
        }
        val data = pcm.array()
        val out = ByteArrayOutputStream()
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray()).putInt(36 + data.size).put("WAVE".toByteArray())
        header.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        header.putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * 2).putShort(2).putShort(16)
        header.put("data".toByteArray()).putInt(data.size)
        out.write(header.array())
        out.write(data)
        return out.toByteArray()
    }
}
