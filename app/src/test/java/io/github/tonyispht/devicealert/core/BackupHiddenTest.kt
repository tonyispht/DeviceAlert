package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Test

class BackupHiddenTest {
    @Test fun hiddenDevicesAndHideRulesRoundTrip() {
        val hidden = IgnoredDevices().with("aa:bb:cc:dd:ee:01", "Neighbour TV")
        val mine = IgnoredDevices().with("AA:BB:CC:DD:EE:02", "My buds")
        val rules = HideRules().with(HideRule(HideKind.NAME_PREFIX, "LG TV")).with(HideRule(HideKind.CATEGORY, DeviceCategory.SMART_HOME.name))
        val readNames = mapOf("AA:BB:CC:DD:EE:03" to "Read name")
        val text = Backup.format(emptyList(), DeviceNames(), mine, readNames = readNames, hidden = hidden, hideRules = rules)
        val back = Backup.parse(text)!!
        assertEquals(hidden.entries, back.hidden.entries)
        assertEquals(mine.entries, back.ignored.entries) // the two address lists stay apart
        assertEquals(rules.rules, back.hideRules.rules)
        assertEquals(readNames, back.readNames) // hide rules do not leak into read names
        val plan = Backup.plan(back, emptyList())
        assertEquals(hidden.entries, plan.hidden.entries)
        assertEquals(rules.rules, plan.hideRules.rules)
    }

    @Test fun olderBackupsHaveNone() {
        val back = Backup.parse(Backup.format(emptyList(), DeviceNames()))!!
        assertEquals(0, back.hidden.entries.size)
        assertEquals(0, back.hideRules.rules.size)
    }
}
