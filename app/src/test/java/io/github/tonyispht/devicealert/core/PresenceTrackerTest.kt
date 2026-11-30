package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PresenceTrackerTest {
    private val a = "AA:BB:CC:DD:EE:FF"
    private val b = "11:22:33:44:55:66"
    private val gone = 60_000L
    private val cooldown = 300_000L

    private val clock = FakeClock(1_000_000L)
    private val tracker = PresenceTracker(clock, gone)

    private fun see(address: String = a, cd: Long = cooldown) = tracker.onSighting(address, cd)

    @Test fun firstSightingAlerts() = assertEquals(AlertDecision.ALERT, see())

    @Test fun repeatedPacketsDoNotRetrigger() {
        assertEquals(AlertDecision.ALERT, see())
        repeat(50) {
            clock.advance(100)
            assertEquals(AlertDecision.SUPPRESS, see())
        }
    }

    @Test fun continuousPresenceNeverRealertsEvenAfterCooldown() {
        see()
        repeat(100) {
            clock.advance(10_000) // 1000 s total, well past the cooldown
            assertEquals(AlertDecision.SUPPRESS, see())
        }
    }

    @Test fun scanRestartGapShorterThanGonePeriodDoesNotRetrigger() {
        see()
        clock.advance(gone - 1) // restart gap just under the gone period
        assertEquals(AlertDecision.SUPPRESS, see())
    }

    @Test fun gapOfExactlyGonePeriodWithCooldownElapsedAlerts() {
        val t = PresenceTracker(clock, gone)
        t.onSighting(a, 0) // cooldown 0
        clock.advance(gone)
        assertEquals(AlertDecision.ALERT, t.onSighting(a, 0))
    }

    @Test fun gapOneMillisecondUnderGonePeriodDoesNotAlert() {
        val t = PresenceTracker(clock, gone)
        t.onSighting(a, 0)
        clock.advance(gone - 1)
        assertEquals(AlertDecision.SUPPRESS, t.onSighting(a, 0))
    }

    @Test fun returnAfterGoneButBeforeCooldownIsSuppressed() {
        see()
        clock.advance(gone + 1) // gone, but only ~61 s since alert
        assertEquals(AlertDecision.SUPPRESS, see())
    }

    @Test fun suppressedReturnDoesNotAlertLaterWhileStayingPresent() {
        see()
        clock.advance(gone + 1)
        assertEquals(AlertDecision.SUPPRESS, see()) // returned too early
        repeat(40) { // keeps advertising every 10 s for 400 s, past the cooldown
            clock.advance(10_000)
            assertEquals(AlertDecision.SUPPRESS, see())
        }
    }

    @Test fun cooldownBoundaryExactlyElapsedAlerts() {
        see()
        clock.advance(cooldown) // exactly cooldown since alert, gap >= gone
        assertEquals(AlertDecision.ALERT, see())
    }

    @Test fun cooldownOneMillisecondShortSuppresses() {
        see()
        clock.advance(cooldown - 1)
        assertEquals(AlertDecision.SUPPRESS, see())
    }

    @Test fun cooldownIsMeasuredFromLastAlertNotLastSighting() {
        see()
        clock.advance(200_000)
        assertEquals(AlertDecision.SUPPRESS, see()) // gap 200 s >= gone, cooldown not met
        clock.advance(gone) // 260 s since alert, 60 s since last sighting
        assertEquals(AlertDecision.SUPPRESS, see())
        clock.advance(gone) // 320 s since alert, 60 s since last sighting
        assertEquals(AlertDecision.ALERT, see())
    }

    @Test fun zeroCooldownRealertsAfterGonePeriod() {
        see(cd = 0)
        clock.advance(gone)
        assertEquals(AlertDecision.ALERT, see(cd = 0))
    }

    @Test fun alertAgainAfterLeaveAndReturnPastBoth() {
        assertEquals(AlertDecision.ALERT, see())
        clock.advance(cooldown + gone)
        assertEquals(AlertDecision.ALERT, see())
        clock.advance(1_000)
        assertEquals(AlertDecision.SUPPRESS, see())
    }

    @Test fun devicesAreTrackedIndependently() {
        assertEquals(AlertDecision.ALERT, see(a))
        assertEquals(AlertDecision.ALERT, see(b))
        clock.advance(100)
        assertEquals(AlertDecision.SUPPRESS, see(a))
        assertEquals(AlertDecision.SUPPRESS, see(b))
    }

    @Test fun presentAddressesReflectGonePeriod() {
        see(a)
        clock.advance(30_000)
        see(b)
        assertEquals(setOf(a, b), tracker.presentAddresses())
        clock.advance(40_000) // a last seen 70 s ago, b 40 s ago
        assertEquals(setOf(b), tracker.presentAddresses())
        clock.advance(gone)
        assertTrue(tracker.presentAddresses().isEmpty())
    }

    @Test fun pruneForgetsOldDevicesSoTheyAlertAsNew() {
        see()
        clock.advance(10_000)
        tracker.prune(maxAgeMillis = 10_000)
        assertEquals(AlertDecision.ALERT, see())
    }

    @Test fun pruneKeepsRecentDevices() {
        see()
        clock.advance(9_999)
        tracker.prune(maxAgeMillis = 10_000)
        assertEquals(AlertDecision.SUPPRESS, see())
    }

    @Test fun clearForgetsEverything() {
        see()
        tracker.clear()
        assertEquals(AlertDecision.ALERT, see())
    }

    @Test fun twoEntriesForOneDeviceAlertOnce() {
        // The caller resolves a device to its primary entry; the tracker is keyed by address.
        assertEquals(AlertDecision.ALERT, tracker.onSighting(a, 300_000))
        assertEquals(AlertDecision.SUPPRESS, tracker.onSighting(a, 60_000))
    }
}
