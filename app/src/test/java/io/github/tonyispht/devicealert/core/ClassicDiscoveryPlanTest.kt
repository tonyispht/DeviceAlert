package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassicDiscoveryPlanTest {
    @Test fun offByDefault() = assertFalse(AppSettings().classicDiscovery)

    @Test fun neverRunsWithoutEntriesOrWhenDisabled() {
        assertFalse(ClassicDiscoveryPlan.shouldRun(settingEnabled = false, enabledEntryCount = 3))
        assertFalse(ClassicDiscoveryPlan.shouldRun(settingEnabled = true, enabledEntryCount = 0))
        assertTrue(ClassicDiscoveryPlan.shouldRun(settingEnabled = true, enabledEntryCount = 1))
    }

    @Test fun screenOffIsSlower() {
        assertEquals(60_000L, ClassicDiscoveryPlan.intervalMillis(true))
        assertTrue(ClassicDiscoveryPlan.intervalMillis(false) > ClassicDiscoveryPlan.intervalMillis(true))
    }
}
