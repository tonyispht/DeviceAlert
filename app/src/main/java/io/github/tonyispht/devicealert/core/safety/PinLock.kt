package io.github.tonyispht.devicealert.core.safety

import java.security.MessageDigest
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** PIN rules: how it is stored and how fast it may be guessed. */
object PinLock {
    const val MIN_DIGITS = 4
    const val MAX_DIGITS = 12
    const val FREE_TRIES = 5
    private const val ITERATIONS = 120_000
    private const val FIRST_WAIT_MILLIS = 30_000L
    private const val MAX_WAIT_MILLIS = 15 * 60_000L

    fun valid(pin: String): Boolean = pin.length in MIN_DIGITS..MAX_DIGITS && pin.all { it in '0'..'9' }

    fun hash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256)).encoded

    fun matches(pin: String, salt: ByteArray, expected: ByteArray): Boolean = MessageDigest.isEqual(hash(pin, salt), expected)

    /** How long to wait after [failures] wrong PINs in a row. */
    fun waitMillis(failures: Int): Long =
        if (failures < FREE_TRIES) 0 else minOf(MAX_WAIT_MILLIS, FIRST_WAIT_MILLIS shl minOf(failures - FREE_TRIES, 10))
}
