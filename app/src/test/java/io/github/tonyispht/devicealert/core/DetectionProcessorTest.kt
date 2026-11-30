package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectionProcessorTest {
    private val clock = FakeClock(1_000_000L)
    private val tracker = PresenceTracker(clock, 60_000)
    private val processor = DetectionProcessor(tracker, clock)

    private val addr = "AA:BB:CC:DD:EE:FF"
    private fun obs(address: String = addr, name: String? = "Gadget", rssi: Int = -60) =
        Observation(address, name, null, rssi)

    private val macEntry = WatchEntry(1, "By address", MatchType.MAC, addr)
    private val nameEntry = WatchEntry(2, "By name", MatchType.NAME, "Gadget")

    @Test fun unmatchedDeviceIsIgnored() {
        processor.setEntries(listOf(macEntry))
        assertNull(processor.process(obs(address = "11:22:33:44:55:66")))
        assertTrue(processor.currentDevices().isEmpty())
    }

    @Test fun firstMatchAlertsThenRepeatsDoNot() {
        processor.setEntries(listOf(macEntry))
        val d = processor.process(obs())
        assertNotNull(d)
        assertEquals("By address", d!!.entry.label)
        assertEquals(addr, d.address)
        assertEquals("Gadget", d.advertisedName)
        repeat(10) { clock.advance(200); assertNull(processor.process(obs())) }
    }

    @Test fun deviceMatchingMacAndNameAlertsOnceWithMacEntry() {
        processor.setEntries(listOf(nameEntry, macEntry))
        val d = processor.process(obs())
        assertEquals(1L, d!!.entry.id)
        clock.advance(100)
        assertNull(processor.process(obs()))
    }

    @Test fun lowercaseAddressFromScannerIsNormalized() {
        processor.setEntries(listOf(macEntry))
        assertEquals(addr, processor.process(obs(address = addr.lowercase()))!!.address)
    }

    @Test fun twoDevicesEachAlertOnce() {
        val other = "11:22:33:44:55:66"
        processor.setEntries(listOf(macEntry, WatchEntry(3, "Other", MatchType.MAC, other)))
        assertNotNull(processor.process(obs()))
        assertNotNull(processor.process(obs(address = other, name = null)))
        clock.advance(100)
        assertNull(processor.process(obs()))
        assertNull(processor.process(obs(address = other, name = null)))
        assertEquals(2, processor.currentDevices().size)
    }

    @Test fun currentDevicesSortedByStrongestSignalAndExpireAfterGonePeriod() {
        val other = "11:22:33:44:55:66"
        processor.setEntries(listOf(macEntry, WatchEntry(3, "Other", MatchType.MAC, other)))
        processor.process(obs(rssi = -80))
        processor.process(obs(address = other, rssi = -40))
        assertEquals(listOf(other, addr), processor.currentDevices().map { it.address })
        clock.advance(60_000)
        assertTrue(processor.currentDevices().isEmpty())
    }

    @Test fun removingEntryDropsDeviceFromCurrentList() {
        processor.setEntries(listOf(macEntry))
        processor.process(obs())
        processor.setEntries(emptyList())
        assertTrue(processor.currentDevices().isEmpty())
    }

    @Test fun disabledEntryDoesNotAlert() {
        processor.setEntries(listOf(macEntry.copy(enabled = false)))
        assertNull(processor.process(obs()))
    }

    @Test fun entryCooldownIsUsed() {
        processor.setEntries(listOf(macEntry.copy(cooldownSeconds = 120)))
        assertNotNull(processor.process(obs()))
        clock.advance(61_000)
        assertNull(processor.process(obs())) // gone but cooldown (120 s) not elapsed
        clock.advance(61_000)
        assertNotNull(processor.process(obs())) // 122 s since alert, 61 s gap
    }

    @Test fun scanRestartDoesNotRetrigger() {
        processor.setEntries(listOf(macEntry))
        assertNotNull(processor.process(obs()))
        // A scan restart is a short gap in packets; the processor and tracker persist across it.
        clock.advance(5_000)
        assertNull(processor.process(obs()))
    }

    @Test fun clearForgetsDevices() {
        processor.setEntries(listOf(macEntry))
        processor.process(obs())
        processor.clear()
        assertTrue(processor.currentDevices().isEmpty())
        assertNotNull(processor.process(obs()))
    }
}
