package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanPlannerTest {
    private fun mac(id: Long, value: String = "AA:BB:CC:DD:EE:0$id", enabled: Boolean = true) =
        WatchEntry(id = id, label = "m$id", matchType = MatchType.MAC, matchValue = value, enabled = enabled)

    private fun name(
        id: Long,
        value: String = "Dev$id",
        contains: Boolean = false,
        ignoreCase: Boolean = false,
        enabled: Boolean = true,
    ) = WatchEntry(
        id = id, label = "n$id", matchType = MatchType.NAME, matchValue = value,
        nameContains = contains, nameIgnoreCase = ignoreCase, enabled = enabled,
    )

    @Test fun emptyListNeverScans() {
        assertEquals(ScanPlan.None(NoScanReason.NO_ENTRIES), ScanPlanner.plan(emptyList(), screenOn = true))
        assertEquals(ScanPlan.None(NoScanReason.NO_ENTRIES), ScanPlanner.plan(emptyList(), screenOn = false))
    }

    @Test fun allDisabledNeverScans() {
        val entries = listOf(mac(1, enabled = false), name(2, enabled = false))
        assertEquals(ScanPlan.None(NoScanReason.NO_ENTRIES), ScanPlanner.plan(entries, true))
        assertEquals(ScanPlan.None(NoScanReason.NO_ENTRIES), ScanPlanner.plan(entries, false))
    }

    @Test fun screenOffUsesOneFilterPerExactEntry() {
        val plan = ScanPlanner.plan(listOf(mac(1), name(2)), screenOn = false)
        assertEquals(
            ScanPlan.Filtered(listOf(FilterSpec(name = "Dev2"), FilterSpec(address = "AA:BB:CC:DD:EE:01"))),
            plan,
        )
    }

    @Test fun screenOnWithMacEntryUsesBroadScanToCoverRandomAddresses() {
        assertEquals(ScanPlan.Broad, ScanPlanner.plan(listOf(mac(1)), screenOn = true))
    }

    @Test fun screenOnWithOnlyExactNamesStaysFiltered() {
        val plan = ScanPlanner.plan(listOf(name(1), name(2)), screenOn = true)
        assertTrue(plan is ScanPlan.Filtered)
        assertEquals(2, (plan as ScanPlan.Filtered).filters.size)
    }

    @Test fun screenOnWithLooseNameUsesBroad() {
        assertEquals(ScanPlan.Broad, ScanPlanner.plan(listOf(name(1, contains = true)), true))
        assertEquals(ScanPlan.Broad, ScanPlanner.plan(listOf(name(1, ignoreCase = true)), true))
    }

    @Test fun screenOffSkipsLooseNamesButKeepsExactOnes() {
        val plan = ScanPlanner.plan(listOf(name(1, contains = true), name(2)), screenOn = false)
        assertEquals(ScanPlan.Filtered(listOf(FilterSpec(name = "Dev2"))), plan)
    }

    @Test fun screenOffWithOnlyLooseNamesWaitsForScreen() {
        val plan = ScanPlanner.plan(listOf(name(1, contains = true)), screenOn = false)
        assertEquals(ScanPlan.None(NoScanReason.WAITING_FOR_SCREEN_ON), plan)
    }

    @Test fun duplicateFiltersAreMergedAndOrderIsStable() {
        val a = ScanPlanner.filterSpecs(listOf(name(1, "Zed"), name(2, "Alpha"), name(3, "Zed"), mac(4), mac(5, "aa:bb:cc:dd:ee:04")))
        val b = ScanPlanner.filterSpecs(listOf(mac(4), name(2, "Alpha"), name(1, "Zed")))
        assertEquals(b, a)
        assertEquals(3, a.size)
    }

    @Test fun disabledEntriesGetNoFilter() {
        assertTrue(ScanPlanner.filterSpecs(listOf(mac(1, enabled = false), name(2, enabled = false))).isEmpty())
    }

    @Test fun invalidMacValueGetsNoFilter() {
        assertTrue(ScanPlanner.filterSpecs(listOf(mac(1, value = "garbage"))).isEmpty())
    }

    @Test fun filterCountIgnoresLooseEntries() {
        assertEquals(2, ScanPlanner.hardwareFilterCount(listOf(mac(1), name(2), name(3, contains = true))))
    }

    @Test fun planChangesWhenEntriesChangeSoScannerRestarts() {
        val before = ScanPlanner.plan(listOf(name(1)), false)
        val after = ScanPlanner.plan(listOf(name(1), name(2)), false)
        assertTrue(before != after)
        assertEquals(before, ScanPlanner.plan(listOf(name(1)), false))
    }

    @Test fun newDeviceSoundListensWithScreenOffEvenWithNoEntries() {
        val off = ScanPlanner.plan(emptyList(), screenOn = false, newDeviceSoundScreenOff = true)
        assertEquals(ScanPlan.Filtered(ScanPlanner.NEW_DEVICE_FILTERS.sortedWith(compareBy({ it.address ?: "" }, { it.name ?: "" }, { it.manufacturerId ?: -1 }))), off)
    }

    @Test fun newDeviceSoundAddsNothingWithScreenOnOrWhenSwitchedOff() {
        assertEquals(ScanPlan.None(NoScanReason.NO_ENTRIES), ScanPlanner.plan(emptyList(), screenOn = true, newDeviceSoundScreenOff = true))
        assertEquals(ScanPlan.None(NoScanReason.NO_ENTRIES), ScanPlanner.plan(emptyList(), screenOn = false, newDeviceSoundScreenOff = false))
    }

    @Test fun newDeviceSoundFiltersJoinTheWatchListFilters() {
        val plan = ScanPlanner.plan(listOf(name(1)), screenOn = false, newDeviceSoundScreenOff = true) as ScanPlan.Filtered
        assertTrue(plan.filters.any { it.name == "Dev1" })
        assertTrue(plan.filters.containsAll(ScanPlanner.NEW_DEVICE_FILTERS))
    }
}
