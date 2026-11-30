package io.github.tonyispht.devicealert.core

/** Timing for the optional Classic Bluetooth discovery. Discovery is slow and power hungry, so it runs in short cycles. */
object ClassicDiscoveryPlan {
    const val SCREEN_ON_INTERVAL_MILLIS = 60_000L
    const val SCREEN_OFF_INTERVAL_MILLIS = 180_000L

    /** Longest a single discovery may run before the app cancels it (the system stops it after about 12 s). */
    const val MAX_CYCLE_MILLIS = 20_000L

    fun intervalMillis(screenOn: Boolean): Long = if (screenOn) SCREEN_ON_INTERVAL_MILLIS else SCREEN_OFF_INTERVAL_MILLIS

    /** Discovery runs only when the user turned it on and there is something to look for. */
    fun shouldRun(settingEnabled: Boolean, enabledEntryCount: Int): Boolean = settingEnabled && enabledEntryCount > 0
}
