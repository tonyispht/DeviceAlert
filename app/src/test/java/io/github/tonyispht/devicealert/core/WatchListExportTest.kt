package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchListExportTest {
    private fun e(label: String, type: MatchType, value: String) =
        WatchEntry(label = label, matchType = type, matchValue = value)

    @Test fun exportThenImportGivesTheSameDevices() {
        val original = listOf(
            e("My watch", MatchType.MAC, "AA:BB:CC:DD:EE:FF"),
            e("Brand", MatchType.MAC_PREFIX, "CC:61:E5"),
            e("Tag", MatchType.NAME, "Tag"),
            e("11:22:33:44:55:66", MatchType.MAC, "11:22:33:44:55:66"),
        )
        val back = WatchListImport.parse(WatchListExport.format(original), emptyList()).entries
        assertEquals(original.map { it.matchType to it.matchValue }.toSet(), back.map { it.matchType to it.matchValue }.toSet())
        assertEquals("My watch", back.first { it.matchValue == "AA:BB:CC:DD:EE:FF" }.label)
        assertEquals("Brand", back.first { it.matchType == MatchType.MAC_PREFIX }.label)
    }

    @Test fun defaultLabelsAreNotRepeated() {
        val text = WatchListExport.format(listOf(e("AA:BB:CC:DD:EE:FF", MatchType.MAC, "AA:BB:CC:DD:EE:FF")))
        assertTrue(text.lines().contains("AA:BB:CC:DD:EE:FF"))
    }

    @Test fun commasInLabelsDoNotBreakTheLine() {
        val back = WatchListImport.parse(WatchListExport.format(listOf(e("Mine, blue", MatchType.MAC, "AA:BB:CC:DD:EE:FF"))), emptyList())
        assertEquals(1, back.entries.size)
        assertEquals("Mine  blue", back.entries.single().label)
    }

    @Test fun emptyListStillWritesOnlyComments() {
        val text = WatchListExport.format(emptyList())
        assertTrue(text.lines().filter { it.isNotBlank() }.all { it.startsWith("#") })
    }
}
