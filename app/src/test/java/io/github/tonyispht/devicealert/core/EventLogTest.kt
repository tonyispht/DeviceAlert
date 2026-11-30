package io.github.tonyispht.devicealert.core

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class EventLogTest {
    @Test
    fun keepsOnlyNewestLines() {
        val log = EventLogBuffer(capacity = 3)
        (1..5).forEach { log.add("e$it") }
        assertEquals(listOf("e3", "e4", "e5"), log.all())
    }

    @Test
    fun initialLinesAreTrimmedAndNewlinesFlattened() {
        val log = EventLogBuffer(capacity = 2, initial = listOf("a", "b", "c"))
        log.add("x\ny")
        assertEquals(listOf("c", "x y"), log.all())
    }

    @Test
    fun redactsMacAddressesInBothStyles() {
        val out = LogRedactor.redact("saw AA:BB:CC:DD:EE:FF and aa-bb-cc-dd-ee-ff")
        assertFalse(out.contains("AA:BB", ignoreCase = true))
        assertFalse(out.contains("aa-bb", ignoreCase = true))
        assertEquals(2, Regex("XX:XX:XX:XX:XX:XX").findAll(out).count())
    }

    @Test
    fun redactsNamesCaseInsensitivelyLongestFirst() {
        val out = LogRedactor.redact("Test Watch Pro near test watch", listOf("Test Watch", "Test Watch Pro"))
        assertEquals("<name> near <name>", out)
    }

    @Test
    fun shortNamesAreIgnoredAndPlainTextSurvives() {
        val out = LogRedactor.redact("scanner started", listOf("a", ""))
        assertTrue(out == "scanner started")
    }
}
