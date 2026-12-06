package io.github.tonyispht.devicealert.core.signal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SightingExportTest {
    private val row = ExportRow("AA:BB", "Tag \"1\"", -60, 12.34, null, listOf(0x4c), listOf("fd6f"), 30, 2)

    @Test fun jsonEscapesAndFormats() {
        val j = SightingExport.toJson(listOf(row), "now")
        assertTrue(j.contains("\"name\": \"Tag \\\"1\\\"\""))
        assertTrue(j.contains("\"distance_ft\": 12.3"))
        assertTrue(j.contains("\"tx_power_dbm\": null"))
        assertTrue(j.contains("\"004c\""))
    }

    @Test fun csvQuotesAndBlocksFormulas() {
        val c = SightingExport.toCsv(listOf(row.copy(name = "=SUM(A1)")))
        val lines = c.trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[1].contains("'=SUM(A1)"))
        val quoted = SightingExport.toCsv(listOf(row)).lines()[1]
        assertTrue(quoted.contains("\"Tag \"\"1\"\"\""))
    }
}
