package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Monitoring with the screen on but the app closed must still hear devices that are not on the watch list. */
class BackgroundScanTest {
    private val byName = WatchEntry(label = "x", matchType = MatchType.NAME, matchValue = "x")

    @Test fun newDeviceSoundListensToEverythingWhileTheScreenIsOn() {
        assertEquals(ScanPlan.Broad, ScanPlanner.plan(emptyList(), screenOn = true, newDeviceSound = true))
        assertEquals(ScanPlan.Broad, ScanPlanner.plan(listOf(byName), screenOn = true, newDeviceSound = true))
    }

    @Test fun recordingLocationsListensToEverythingWhileTheScreenIsOn() {
        assertEquals(ScanPlan.Broad, ScanPlanner.plan(emptyList(), screenOn = true, recording = true))
        assertEquals(ScanPlan.Broad, ScanPlanner.plan(listOf(byName), screenOn = true, recording = true))
    }

    @Test fun recordingKeepsListeningThroughFiltersWithTheScreenOff() {
        assertTrue(ScanPlanner.plan(emptyList(), screenOn = false, recording = true) is ScanPlan.Filtered)
    }

    @Test fun withNeitherNothingChanges() {
        assertTrue(ScanPlanner.plan(listOf(byName), screenOn = true) is ScanPlan.Filtered)
        assertEquals(ScanPlan.None(NoScanReason.NO_ENTRIES), ScanPlanner.plan(emptyList(), screenOn = true))
    }
}
