package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchListImportTest {
    private val mac = "AA:BB:CC:DD:EE:FF"

    @Test fun readsMacsAndNamesOnePerLine() {
        val r = WatchListImport.parse("AA:BB:CC:DD:EE:FF\nTest Watch\n11-22-33-44-55-66\n", emptyList())
        assertEquals(3, r.entries.size)
        assertEquals(MatchType.MAC, r.entries[0].matchType)
        assertEquals(MatchType.NAME, r.entries[1].matchType)
        assertEquals("Test Watch", r.entries[1].matchValue)
        assertEquals("11:22:33:44:55:66", r.entries[2].matchValue)
        assertEquals(mac, r.entries[0].label)
    }

    @Test fun labelCommaMacSetsLabel() {
        val r = WatchListImport.parse("My watch, aabbccddeeff", emptyList())
        assertEquals("My watch", r.entries.single().label)
        assertEquals(mac, r.entries.single().matchValue)
    }

    @Test fun nameWithCommaStaysAName() {
        val r = WatchListImport.parse("Tag, blue", emptyList())
        assertEquals("Tag, blue", r.entries.single().matchValue)
        assertEquals(MatchType.NAME, r.entries.single().matchType)
    }

    @Test fun skipsBlankLinesAndComments() {
        val r = WatchListImport.parse("\n# my list\n   \nTag\r\n", emptyList())
        assertEquals(listOf("Tag"), r.entries.map { it.matchValue })
        assertTrue(r.invalid.isEmpty())
    }

    @Test fun countsDuplicatesWithinFileAndAgainstExisting() {
        val existing = listOf(WatchEntry(id = 1, label = "x", matchType = MatchType.MAC, matchValue = mac))
        val r = WatchListImport.parse("aa-bb-cc-dd-ee-ff\nTag\nTag\n", existing)
        assertEquals(listOf("Tag"), r.entries.map { it.matchValue })
        assertEquals(2, r.duplicates)
    }

    @Test fun handlesByteOrderMarkOnFirstLine() {
        val r = WatchListImport.parse("﻿Tag", emptyList())
        assertEquals("Tag", r.entries.single().matchValue)
    }

    @Test fun emptyInputGivesNothing() {
        val r = WatchListImport.parse("", emptyList())
        assertTrue(r.entries.isEmpty() && r.duplicates == 0 && r.invalid.isEmpty())
    }
}
