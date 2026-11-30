package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceMatcherTest {
    private val addr = "AA:BB:CC:DD:EE:FF"

    private fun obs(
        address: String = addr,
        record: String? = "Gadget",
        cached: String? = null,
        rssi: Int = -60,
    ) = Observation(address, record, cached, rssi)

    private fun mac(id: Long = 1, value: String = addr, minRssi: Int? = null, enabled: Boolean = true) =
        WatchEntry(id = id, label = "m$id", matchType = MatchType.MAC, matchValue = value, minRssi = minRssi, enabled = enabled)

    private fun name(
        id: Long = 2,
        value: String = "Gadget",
        contains: Boolean = false,
        ignoreCase: Boolean = false,
        minRssi: Int? = null,
        enabled: Boolean = true,
    ) = WatchEntry(
        id = id, label = "n$id", matchType = MatchType.NAME, matchValue = value,
        nameContains = contains, nameIgnoreCase = ignoreCase, minRssi = minRssi, enabled = enabled,
    )

    @Test fun macMatchesRegardlessOfCaseAndSeparator() {
        assertTrue(DeviceMatcher.matches(mac(), obs(address = "aa:bb:cc:dd:ee:ff")))
        assertTrue(DeviceMatcher.matches(mac(value = "aabbccddeeff"), obs()))
    }

    @Test fun macDoesNotMatchOtherAddress() =
        assertFalse(DeviceMatcher.matches(mac(), obs(address = "11:22:33:44:55:66")))

    @Test fun macEntryWithInvalidValueNeverMatches() =
        assertFalse(DeviceMatcher.matches(mac(value = "garbage"), obs()))

    @Test fun nameExactIsCaseSensitive() {
        assertTrue(DeviceMatcher.matches(name(), obs()))
        assertFalse(DeviceMatcher.matches(name(value = "gadget"), obs()))
    }

    @Test fun nameExactRejectsSubstring() = assertFalse(DeviceMatcher.matches(name(value = "Gadg"), obs()))

    @Test fun nameIgnoreCase() = assertTrue(DeviceMatcher.matches(name(value = "gAdGeT", ignoreCase = true), obs()))

    @Test fun nameContains() {
        assertTrue(DeviceMatcher.matches(name(value = "adge", contains = true), obs()))
        assertFalse(DeviceMatcher.matches(name(value = "ADGE", contains = true), obs()))
    }

    @Test fun nameContainsIgnoreCase() =
        assertTrue(DeviceMatcher.matches(name(value = "ADGE", contains = true, ignoreCase = true), obs()))

    @Test fun nameMatchesCachedNameWhenRecordMissing() {
        assertTrue(DeviceMatcher.matches(name(), obs(record = null, cached = "Gadget")))
    }

    @Test fun nameMatchesRecordWhenCachedDiffers() {
        assertTrue(DeviceMatcher.matches(name(), obs(record = "Gadget", cached = "Old Name")))
    }

    @Test fun noNamesNoMatch() = assertFalse(DeviceMatcher.matches(name(), obs(record = null, cached = null)))

    @Test fun emptyNameValueNeverMatches() =
        assertFalse(DeviceMatcher.matches(name(value = "", contains = true), obs(record = "")))

    @Test fun disabledEntryNeverMatches() {
        assertFalse(DeviceMatcher.matches(mac(enabled = false), obs()))
        assertFalse(DeviceMatcher.matches(name(enabled = false), obs()))
    }

    @Test fun minRssiBoundaryIsInclusive() {
        assertTrue(DeviceMatcher.matches(mac(minRssi = -70), obs(rssi = -70)))
        assertFalse(DeviceMatcher.matches(mac(minRssi = -70), obs(rssi = -71)))
        assertTrue(DeviceMatcher.matches(name(minRssi = -70), obs(rssi = -69)))
    }

    @Test fun primaryMatchNullWhenNothingMatches() =
        assertNull(DeviceMatcher.primaryMatch(listOf(mac(value = "11:22:33:44:55:66")), obs()))

    @Test fun deviceMatchingMacAndNameYieldsOnePrimaryPreferringMac() {
        val entries = listOf(name(id = 1), mac(id = 5))
        assertEquals(2, DeviceMatcher.matchingEntries(entries, obs()).size)
        assertEquals(5L, DeviceMatcher.primaryMatch(entries, obs())?.id)
    }

    @Test fun primaryAmongSameTypeIsLowestId() {
        val entries = listOf(name(id = 9), name(id = 3, value = "Gad", contains = true))
        assertEquals(3L, DeviceMatcher.primaryMatch(entries, obs())?.id)
    }

    @Test fun primaryIgnoresDisabledEntries() {
        val entries = listOf(mac(id = 1, enabled = false), name(id = 2))
        assertEquals(2L, DeviceMatcher.primaryMatch(entries, obs())?.id)
    }

    @Test fun needsSoftwareMatchingOnlyForLooseNameModes() {
        assertFalse(name().needsSoftwareMatching)
        assertTrue(name(contains = true).needsSoftwareMatching)
        assertTrue(name(ignoreCase = true).needsSoftwareMatching)
        assertFalse(mac().needsSoftwareMatching)
    }
}
