package io.github.tonyispht.devicealert.core

import io.github.tonyispht.devicealert.core.devicedb.AddressKind
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentity
import io.github.tonyispht.devicealert.core.devicedb.FindHub
import io.github.tonyispht.devicealert.core.signal.Fingerprint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackerGapsTest {
    private val id = "ab".repeat(20)
    private val beacon = DeviceIdentity(null, "Beacon", "Eddystone beacon", null, AddressKind.RANDOM, emptyList())

    @Test fun findHubFramesAreToldFromEddystone() {
        assertEquals(FindHub.MARKER, FindHub.marker(mapOf("feaa" to "40$id")))
        assertEquals(FindHub.MARKER_SEPARATED, FindHub.marker(mapOf("FEAA" to "41${id}00")))
        assertNull(FindHub.marker(mapOf("feaa" to "00$id")))
        assertNull(FindHub.marker(mapOf("feaa" to "40ab")))
        assertNull(FindHub.marker(mapOf("fd5a" to "41$id")))
    }

    @Test fun findHubTagCountsAsATracker() {
        val tag = FindHub.refine(beacon, listOf("feaa", FindHub.MARKER_SEPARATED))
        assertTrue(TrackerWatch.isTracker(tag))
        assertTrue(tag.model!!.contains("away"))
        assertEquals(beacon, FindHub.refine(beacon, listOf("feaa")))
    }

    @Test fun screenOffTrackerAlertAndGuardListenForTags() {
        val alert = ScanPlanner.plan(emptyList(), screenOn = false, trackerWatch = true, trackerScreenOff = true)
        val guard = ScanPlanner.plan(emptyList(), screenOn = false, guard = true)
        for (plan in listOf(alert, guard)) {
            val filters = (plan as ScanPlan.Filtered).filters
            assertTrue(filters.containsAll(ScanPlanner.TRACKER_FILTERS))
        }
    }

    @Test fun guardKeepsTrackersApartByAddress() {
        val a = Fingerprint.guardKey("4A:00:00:00:00:01", null, listOf(0x004C), emptyList(), tracker = true)
        val b = Fingerprint.guardKey("4A:00:00:00:00:02", null, listOf(0x004C), emptyList(), tracker = true)
        assertNotEquals(a, b)
        assertEquals(
            Fingerprint.guardKey("4A:00:00:00:00:01", null, listOf(0x004C), emptyList(), tracker = false),
            Fingerprint.guardKey("4A:00:00:00:00:02", null, listOf(0x004C), emptyList(), tracker = false),
        )
    }
}
