package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Test

class BackoffAndWatchdogTest {
    @Test fun backoffDoublesThenCaps() {
        val b = Backoff(baseMillis = 2_000, maxMillis = 60_000)
        assertEquals(2_000L, b.nextDelayMillis())
        assertEquals(4_000L, b.nextDelayMillis())
        assertEquals(8_000L, b.nextDelayMillis())
        assertEquals(16_000L, b.nextDelayMillis())
        assertEquals(32_000L, b.nextDelayMillis())
        assertEquals(60_000L, b.nextDelayMillis())
        repeat(100) { assertEquals(60_000L, b.nextDelayMillis()) }
    }

    @Test fun backoffResetStartsOver() {
        val b = Backoff()
        b.nextDelayMillis(); b.nextDelayMillis()
        b.reset()
        assertEquals(0, b.failures)
        assertEquals(2_000L, b.nextDelayMillis())
    }

    @Test fun watchdogRestartsStoppedScanner() {
        assertEquals(WatchdogAction.RESTART, ScanWatchdog.decide(true, false, false, 0))
    }

    @Test fun watchdogLeavesHealthyScannerAlone() {
        assertEquals(WatchdogAction.NONE, ScanWatchdog.decide(true, true, false, 60_000))
    }

    @Test fun watchdogIgnoresNoResultsBecauseThatIsNotAFailure() {
        // Scanning, young, nothing in range: still healthy.
        assertEquals(WatchdogAction.NONE, ScanWatchdog.decide(true, true, false, 100_000))
    }

    @Test fun watchdogRestartsOverdueScan() {
        val limit = ScanWatchdog.RESTART_INTERVAL_MILLIS + ScanWatchdog.GRACE_MILLIS
        assertEquals(WatchdogAction.NONE, ScanWatchdog.decide(true, true, false, limit))
        assertEquals(WatchdogAction.RESTART, ScanWatchdog.decide(true, true, false, limit + 1))
    }

    @Test fun watchdogDoesNothingWhenNoScanIsWanted() {
        assertEquals(WatchdogAction.NONE, ScanWatchdog.decide(false, false, false, 0))
        assertEquals(WatchdogAction.NONE, ScanWatchdog.decide(false, true, false, 10_000_000))
    }

    @Test fun watchdogWaitsForPendingRetry() {
        assertEquals(WatchdogAction.NONE, ScanWatchdog.decide(true, false, true, 0))
    }
}
