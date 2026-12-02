package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

private fun device(
    address: String = "AA:BB:CC:DD:EE:01",
    name: String? = "Buds",
    notes: String? = null,
    favorite: Boolean = false,
    type: String? = "Headphones / earbuds",
    first: Long = 1_000, last: Long = 5_000,
    days: Int = 2, sightings: Int = 10, visits: Int = 2, minRssi: Int = -90, maxRssi: Int = -40,
) = CollectionRecord(
    address, name, "Read", "M1", "Title", "Acme", type, DeviceCategory.of(type)?.name, "PUBLIC",
    first, last, minRssi, maxRssi, visits, days, sightings, 0, "004c:10", "180f", notes, favorite,
)

private fun line(r: CollectionRecord) = CollectionBackup.formatDevice(r).split("\t")

class CollectionBackupTest {
    @Test fun deviceRoundTrips() {
        val r = device(notes = "in the car", favorite = true)
        assertEquals(r, CollectionBackup.parseDevice(line(r)))
    }

    @Test fun groupRowRoundTrips() {
        val g = device(address = CollectionGroups.PREFIX + "apple device", name = null, type = "Apple device").copy(addressKind = "RANDOM", peakAtOnce = 40)
        assertEquals(g, CollectionBackup.parseDevice(line(g)))
    }

    @Test fun tabsAndNewlinesInTextCannotBreakTheLine() {
        val r = device(name = "a\tb\nc", notes = "x\r\ny\tz")
        val parts = line(r)
        assertEquals(21, parts.size)
        val back = CollectionBackup.parseDevice(parts)!!
        assertEquals("a b c", back.name); assertEquals("x y z", back.notes)
        assertTrue(CollectionBackup.formatDevice(device(notes = "n".repeat(900))).length < 1_200)
    }

    @Test fun damagedLinesAreRejected() {
        val ok = line(device())
        assertNotNull(CollectionBackup.parseDevice(ok))
        assertNull(CollectionBackup.parseDevice(ok.dropLast(1)))
        assertNull(CollectionBackup.parseDevice(ok.toMutableList().also { it[1] = "not a mac" }))
        assertNull(CollectionBackup.parseDevice(ok.toMutableList().also { it[9] = "abc" }))
        assertNull(CollectionBackup.parseDevice(ok.toMutableList().also { it[9] = "0" }))
        assertNull("last before first", CollectionBackup.parseDevice(ok.toMutableList().also { it[10] = "10" }))
        assertNull(CollectionBackup.parseDevice(ok.toMutableList().also { it[12] = "999" }))
        assertNull(CollectionBackup.parseDevice(ok.toMutableList().also { it[0] = "X" }))
        assertNull(CollectionBackup.parseDevice(ok.toMutableList().also { it[1] = CollectionGroups.PREFIX }))
    }

    @Test fun oddValuesAreCleanedNotTrusted() {
        val p = line(device()).toMutableList()
        p[8] = "WEIRD"; p[11] = "-30"; p[12] = "-80"; p[13] = "-5"; p[14] = "0"; p[15] = "9999999999"; p[1] = "aa-bb-cc-dd-ee-01"
        val r = CollectionBackup.parseDevice(p)!!
        assertEquals("UNKNOWN", r.addressKind)
        assertEquals(-80, r.minRssi); assertEquals(-30, r.maxRssi)
        assertEquals(1, r.visits); assertEquals(1, r.daysSeen); assertEquals(0, r.sightings)
        assertEquals("AA:BB:CC:DD:EE:01", r.address)
    }

    @Test fun dayLines() {
        val d = CollectionDay("AA:BB:CC:DD:EE:01", 20_000, 12, -50)
        assertEquals(d, CollectionBackup.parseDay(CollectionBackup.formatDay(d).split("\t")))
        assertNull(CollectionBackup.parseDay(listOf("D", "AA:BB:CC:DD:EE:01", "-1", "1", "-50")))
        assertNull(CollectionBackup.parseDay(listOf("D", "bad", "1", "1", "-50")))
        assertNull(CollectionBackup.parseDay(listOf("D", "AA:BB:CC:DD:EE:01", "1", "x", "-50")))
        assertNull(CollectionBackup.parseDay(listOf("D", "AA:BB:CC:DD:EE:01", "1", "1")))
    }
}

class CollectionRestoreMergeTest {
    @Test fun newDeviceIsAddedAsIs() {
        val inc = device()
        assertEquals(inc, CollectionBackup.merge(null, inc))
    }

    @Test fun countsAreNotAddedSoRestoringTwiceChangesNothing() {
        val here = device(sightings = 30, days = 4, visits = 3, first = 2_000, last = 9_000, minRssi = -80, maxRssi = -45)
        val backup = device(sightings = 50, days = 3, visits = 5, first = 1_000, last = 6_000, minRssi = -95, maxRssi = -40)
        val once = CollectionBackup.merge(here, backup)
        assertEquals(50, once.sightings); assertEquals(4, once.daysSeen); assertEquals(5, once.visits)
        assertEquals(1_000L, once.firstSeenMillis); assertEquals(9_000L, once.lastSeenMillis)
        assertEquals(-95, once.minRssi); assertEquals(-40, once.maxRssi)
        assertEquals(once, CollectionBackup.merge(once, backup))
    }

    @Test fun yourNotesAndFavoriteOnThisPhoneWin() {
        val here = device(notes = "mine", favorite = false)
        val backup = device(notes = "theirs", favorite = true)
        val r = CollectionBackup.merge(here, backup)
        assertEquals("mine", r.notes); assertTrue(r.favorite)
        assertEquals("theirs", CollectionBackup.merge(device(notes = null), backup).notes)
        assertFalse(CollectionBackup.merge(device(favorite = false), device(favorite = false)).favorite)
    }

    @Test fun missingDetailsAreFilledFromTheBackup() {
        val here = device().copy(type = null, category = null, vendor = null, readName = null, model = null)
        val r = CollectionBackup.merge(here, device())
        assertEquals("Headphones / earbuds", r.type); assertEquals(DeviceCategory.AUDIO.name, r.category)
        assertEquals("Acme", r.vendor); assertEquals("Read", r.readName); assertEquals("M1", r.model)
    }
}

class CollectionCsvTest {
    private val utcMinus5 = ZoneOffset.ofHours(-5)
    private fun csv(vararg rs: CollectionRecord, mine: (CollectionRecord) -> String? = { null }) = CollectionCsv.format(rs.toList(), mine, utcMinus5)

    // Minimal RFC 4180 reader for checking the output.
    private fun parse(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>(); var row = ArrayList<String>(); val cur = StringBuilder(); var q = false; var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                q && c == '"' && text.getOrNull(i + 1) == '"' -> { cur.append('"'); i++ }
                c == '"' -> q = !q
                !q && c == ',' -> { row.add(cur.toString()); cur.clear() }
                !q && c == '\r' && text.getOrNull(i + 1) == '\n' -> { row.add(cur.toString()); cur.clear(); rows.add(row); row = ArrayList(); i++ }
                else -> cur.append(c)
            }
            i++
        }
        return rows
    }

    @Test fun headerAndOneRow() {
        val rows = parse(csv(device(notes = "n", favorite = true), mine = { "My buds" }))
        assertEquals(CollectionCsv.HEADER, rows[0])
        val r = rows[1]
        assertEquals(CollectionCsv.HEADER.size, r.size)
        assertEquals("AA:BB:CC:DD:EE:01", r[0]); assertEquals("My buds", r[1]); assertEquals("Buds", r[2])
        assertEquals("Audio", r[8]); assertEquals("public", r[9]); assertEquals("no", r[10])
        assertEquals("1969-12-31T19:00:01-05:00", r[11]); assertEquals("1969-12-31T19:00:05-05:00", r[12])
        assertEquals("2", r[13]); assertEquals("10", r[14]); assertEquals("-40", r[16]); assertEquals("yes", r[17]); assertEquals("n", r[18])
    }

    @Test fun usesCrLfLineEndings() {
        val text = csv(device())
        assertEquals(2, Regex("\r\n").findAll(text).count())
        assertFalse(text.replace("\r\n", "").contains('\n'))
    }

    @Test fun commasQuotesAndNewlinesAreEscaped() {
        val tricky = "He said \"hi\", then\nleft"
        val rows = parse(csv(device(name = tricky, notes = "a,b")))
        assertEquals(tricky, rows[1][2]); assertEquals("a,b", rows[1][18])
        assertEquals(2, rows.size)
    }

    @Test fun namesThatLookLikeFormulasAreDefused() {
        for (evil in listOf("=1+1", "+cmd", "-2+3", "@SUM(A1)", "\tx", "\rx")) {
            assertTrue("$evil", CollectionCsv.cell(evil).startsWith("'") || CollectionCsv.cell(evil).startsWith("\"'"))
        }
        assertEquals("'=HYPERLINK(\"x\")".let { "\"" + it.replace("\"", "\"\"") + "\"" }, CollectionCsv.cell("=HYPERLINK(\"x\")"))
        assertEquals("plain", CollectionCsv.cell("plain"))
        assertEquals("", CollectionCsv.cell(null))
        val rows = parse(csv(device(name = "=1+1")))
        assertEquals("'=1+1", rows[1][2])
    }

    @Test fun numbersAreNeverMangledEvenWhenNegative() {
        assertEquals("-40", parse(csv(device(maxRssi = -40)))[1][16])
    }

    @Test fun groupRowsHaveNoAddressAndAreMarked() {
        val g = device(address = CollectionGroups.PREFIX + "apple device", name = null).copy(addressKind = "RANDOM")
        val r = parse(csv(g))[1]
        assertEquals("", r[0]); assertEquals("yes", r[10]); assertEquals("random", r[9])
    }

    @Test fun emptyCollectionIsJustTheHeader() {
        assertEquals(1, parse(csv()).size)
    }
}

class BackupCollectionRoundTripTest {
    @Test fun collectionAndDaysSurviveFormatThenParse() {
        val a = device(address = "AA:BB:CC:DD:EE:01", notes = "my buds", favorite = true)
        val b = device(address = "AA:BB:CC:DD:EE:02", name = null, notes = null)
        val days = listOf(CollectionDay(a.address, 20_000, 4, -50), CollectionDay(b.address, 20_001, 1, -80))
        val text = Backup.format(emptyList(), DeviceNames(), collection = listOf(a, b), collectionDays = days)
        val back = Backup.parse(text)!!
        assertEquals(listOf(a, b), back.collection)
        assertEquals(days, back.collectionDays)
    }

    @Test fun backupWithoutCollectionStillParses() {
        val back = Backup.parse(Backup.format(emptyList(), DeviceNames()))!!
        assertEquals(0, back.collection.size)
        assertEquals(0, back.collectionDays.size)
    }
}
