package io.github.tonyispht.devicealert.core

enum class WatchdogAction { NONE, RESTART }

/**
 * Decides whether the scan needs a restart. Silence is never a failure: no results can simply mean no
 * listed device is nearby, so only the scanner's own state and age are checked.
 */
object ScanWatchdog {
    const val RESTART_INTERVAL_MILLIS = 4 * 60_000L
    const val GRACE_MILLIS = 30_000L

    /**
     * @param shouldBeScanning a scan plan exists and nothing (Bluetooth off, permission, etc.) blocks it
     * @param isScanning the scanner believes a scan is running
     * @param retryPending a delayed restart is already scheduled (backoff or rate limit); leave it alone
     * @param millisSinceLastStart age of the running scan
     */
    fun decide(
        shouldBeScanning: Boolean,
        isScanning: Boolean,
        retryPending: Boolean,
        millisSinceLastStart: Long,
        restartIntervalMillis: Long = RESTART_INTERVAL_MILLIS,
        graceMillis: Long = GRACE_MILLIS,
    ): WatchdogAction = when {
        !shouldBeScanning || retryPending -> WatchdogAction.NONE
        !isScanning -> WatchdogAction.RESTART
        millisSinceLastStart > restartIntervalMillis + graceMillis -> WatchdogAction.RESTART
        else -> WatchdogAction.NONE
    }
}
