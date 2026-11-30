package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MacPrefixTest {
    private fun prefixEntry(value: String, id: Long = 1, minRssi: Int? = null) =
        WatchEntry(id = id, label = "p", matchType = MatchType.MAC_PREFIX, matchValue = value, minRssi = minRssi)

    private fun obs(address: String, rssi: Int = -50) = Observation(address, null, null, rssi)

    @Test fun normalizesCommonForms() {
        assertEquals("CC:61:E5", MacAddress.normalizePrefix("cc:61:e5"))
        assertEquals("CC:61:E5", MacAddress.normalizePrefix("CC-61-E5"))
        assertEquals("CC:61:E5", MacAddress.normalizePrefix(" CC:61:E5:* "))
        assertEquals("CC:61:E5", MacAddress.normalizePrefix("CC:61:E5:"))
        assertEquals("CC:61:E5", MacAddress.normalizePrefix("CC61E5*"))
        assertEquals("CC:61", MacAddress.normalizePrefix("CC:61"))
        assertEquals("CC:61:E5:12:34", MacAddress.normalizePrefix("CC:61:E5:12:34"))
    }

    @Test fun rejectsNonPrefixes() {
        assertNull(MacAddress.normalizePrefix("CC")) // one byte is too broad
        assertNull(MacAddress.normalizePrefix("CC61E5")) // bare hex could be a name
        assertNull(MacAddress.normalizePrefix("CC:61:E5:12:34:56")) // full address
        assertNull(MacAddress.normalizePrefix("CC:6"))
        assertNull(MacAddress.normalizePrefix("Test Watch"))
        assertNull(MacAddress.normalizePrefix("ZZ:YY:XX"))
    }

    @Test fun matchesOnlyAtByteBoundary() {
        val e = prefixEntry("CC:61:E5")
        assertTrue(DeviceMatcher.matches(e, obs("CC:61:E5:00:11:22")))
        assertTrue(DeviceMatcher.matches(e, obs("cc-61-e5-aa-bb-cc")))
        assertFalse(DeviceMatcher.matches(e, obs("CC:61:E6:00:11:22")))
        assertFalse(DeviceMatcher.matches(e, obs("CC:61:E500:11:22")))
    }

    @Test fun respectsMinRssiAndEnabled() {
        assertFalse(DeviceMatcher.matches(prefixEntry("CC:61:E5", minRssi = -60), obs("CC:61:E5:00:11:22", rssi = -80)))
        assertFalse(DeviceMatcher.matches(prefixEntry("CC:61:E5").copy(enabled = false), obs("CC:61:E5:00:11:22")))
    }

    @Test fun exactMacWinsOverPrefix() {
        val mac = WatchEntry(id = 5, label = "exact", matchType = MatchType.MAC, matchValue = "CC:61:E5:00:11:22")
        val prefix = prefixEntry("CC:61:E5", id = 1)
        assertEquals("exact", DeviceMatcher.primaryMatch(listOf(prefix, mac), obs("CC:61:E5:00:11:22"))?.label)
    }

    @Test fun planUsesBroadScanOnlyWithScreenOn() {
        val entries = listOf(prefixEntry("CC:61:E5"))
        assertEquals(ScanPlan.Broad, ScanPlanner.plan(entries, screenOn = true))
        assertEquals(ScanPlan.None(NoScanReason.WAITING_FOR_SCREEN_ON), ScanPlanner.plan(entries, screenOn = false))
        assertTrue(entries.single().needsSoftwareMatching)
        assertTrue(ScanPlanner.filterSpecs(entries).isEmpty())
    }

    @Test fun validatorAcceptsNormalizesAndRejects() {
        fun draft(v: String) = WatchEntryDraft(label = "x", matchType = MatchType.MAC_PREFIX, matchValue = v)
        assertEquals("CC:61:E5", WatchEntryValidator.validate(draft("cc-61-e5"), emptyList()).entry?.matchValue)
        assertTrue(ValidationError.PREFIX_INVALID in WatchEntryValidator.validate(draft("CC"), emptyList()).errors)
        assertTrue(ValidationError.VALUE_EMPTY in WatchEntryValidator.validate(draft(" "), emptyList()).errors)
        assertTrue(
            ValidationError.PREFIX_DUPLICATE in
                WatchEntryValidator.validate(draft("CC:61:E5:*"), listOf(prefixEntry("CC:61:E5"))).errors,
        )
    }

    @Test fun importReadsPrefixLines() {
        val r = WatchListImport.parse("CC:61:E5\nMy brand, AA-BB-CC:*\nCC:61:E5:*\nTag\n", emptyList())
        assertEquals(listOf(MatchType.MAC_PREFIX, MatchType.MAC_PREFIX, MatchType.NAME), r.entries.map { it.matchType })
        assertEquals("CC:61:E5:*", r.entries[0].label)
        assertEquals("My brand", r.entries[1].label)
        assertEquals("AA:BB:CC", r.entries[1].matchValue)
        assertEquals(1, r.duplicates)
    }
}
