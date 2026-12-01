package io.github.tonyispht.devicealert.flash

/** How long the red border flash stays up. Follows the alert length but never too brief to notice or too long to drain. */
object FlashSpec {
    const val MIN_SECONDS = 5
    const val MAX_SECONDS = 30
    fun seconds(alertSeconds: Int): Int = alertSeconds.coerceIn(MIN_SECONDS, MAX_SECONDS)
}
