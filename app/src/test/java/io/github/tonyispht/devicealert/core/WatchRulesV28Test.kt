package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchRulesV28Test {
    private fun obs(name: String? = null, mfg: Map<Int, String> = emptyMap(), uuids: List<String> = emptyList()) =
        Observation("AA:BB:CC:DD:EE:FF", name, null, -60, mfg, uuids)

    private fun entry(type: MatchType, value: String, ignoreCase: Boolean = false) =
        WatchEntry(1, "x", type, value, nameIgnoreCase = ignoreCase)

    @Test fun wildcardName() {
        val e = entry(MatchType.NAME, "Govee_H50*")
        assertTrue(DeviceMatcher.matches(e, obs("Govee_H5075_1234")))
        assertFalse(DeviceMatcher.matches(e, obs("My Govee_H5075")))
        assertTrue(DeviceMatcher.matches(entry(MatchType.NAME, "tag-?", true), obs("TAG-7")))
        assertTrue(e.needsSoftwareMatching)
    }

    @Test fun companyRule() {
        val rule = DeviceRule.parse("COMPANY:004C")
        assertNotNull(rule)
        assertEquals("COMPANY:004c", rule!!.encode())
        assertEquals(0x004c, rule.companyId)
        val e = entry(MatchType.DEVICE_RULE, rule.encode())
        assertTrue(DeviceMatcher.matches(e, obs(mfg = mapOf(0x004c to "0215"))))
        assertFalse(DeviceMatcher.matches(e, obs(mfg = mapOf(0x0006 to "00"))))
    }

    @Test fun uuidRule() {
        val rule = DeviceRule.parse("UUID:FD6F")!!
        assertEquals("UUID:fd6f", rule.encode())
        val e = entry(MatchType.DEVICE_RULE, rule.encode())
        assertTrue(DeviceMatcher.matches(e, obs(uuids = listOf("FD6F"))))
        assertFalse(DeviceMatcher.matches(e, obs(uuids = listOf("180f"))))
    }

    @Test fun badRulesRejected() {
        assertEquals(null, DeviceRule.parse("COMPANY:zz"))
        assertEquals(null, DeviceRule.parse("UUID:"))
    }
}
