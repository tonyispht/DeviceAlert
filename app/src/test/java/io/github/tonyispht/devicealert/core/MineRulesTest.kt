package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MineRulesTest {
    private val clock = FakeClock(1_000_000L)
    private val processor = DetectionProcessor(PresenceTracker(clock, 60_000), clock)
    private val addr = "AA:BB:CC:DD:EE:FF"
    private fun obs() = Observation(addr, "Gadget", null, -60)

    private val prefixEntry = WatchEntry(3, "Prefix", MatchType.MAC_PREFIX, "AA:BB:CC")
    private val macEntry = WatchEntry(1, "By address", MatchType.MAC, addr)
    private val nameEntry = WatchEntry(2, "By name", MatchType.NAME, "Gadget")
    private val category = CategoryWatch.entries(setOf(DeviceCategory.AUDIO.name)).single()

    private fun mine() = IgnoredDevices().with(addr.lowercase(), "My earbuds")

    @Test fun onlySpecificEntriesCount() {
        assertEquals(listOf(macEntry, nameEntry), MineRules.entriesFor(listOf(prefixEntry, macEntry, nameEntry, category), isMine = true))
        assertEquals(4, MineRules.entriesFor(listOf(prefixEntry, macEntry, nameEntry, category), isMine = false).size)
    }

    @Test fun myDeviceSkipsGeneralRules() {
        processor.setEntries(listOf(prefixEntry))
        processor.mine = mine()
        assertNull(processor.process(obs()))
    }

    @Test fun otherDevicesStillMatchGeneralRules() {
        processor.setEntries(listOf(prefixEntry))
        processor.mine = mine()
        assertNotNull(processor.process(Observation("AA:BB:CC:00:00:01", null, null, -60)))
    }

    @Test fun myDeviceAlertsWhenNamedSpecifically() {
        processor.setEntries(listOf(prefixEntry, macEntry))
        processor.mine = mine()
        assertEquals("By address", processor.process(obs())?.entry?.label)
    }

    @Test fun notMineAlertsAsBefore() {
        processor.setEntries(listOf(prefixEntry))
        assertNotNull(processor.process(obs()))
    }
}
