package io.github.tonyispht.devicealert.core

import io.github.tonyispht.devicealert.core.devicedb.AddressKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun sighting(
    address: String = "AA:BB:CC:DD:EE:01",
    name: String? = null,
    rssi: Int = -60,
    title: String? = null,
    vendor: String? = null,
    type: String? = null,
    kind: AddressKind = AddressKind.PUBLIC,
    mfr: String? = null,
    services: String? = null,
) = CollectionSighting(address, name, rssi, title, vendor, type, null, kind, mfr, services)

private val sameDay = { _: Long -> 100L }
private const val DAY = 86_400_000L

class CollectionAggregatorTest {
    @Test fun stableAddressIsKeptAtOnceAndMerged() {
        val a = CollectionAggregator()
        a.onSighting(sighting(rssi = -70), 1_000)
        a.onSighting(sighting(rssi = -40, name = "Tag"), 2_000)
        a.onSighting(sighting(rssi = -90), 3_000)
        val out = a.drain(4_000)
        assertEquals(1, out.size)
        val d = out[0]
        assertEquals(3, d.count)
        assertEquals(-90, d.minRssi); assertEquals(-40, d.maxRssi)
        assertEquals(1_000L, d.firstMillis); assertEquals(3_000L, d.lastMillis)
        assertEquals("Tag", d.name)
        assertTrue(a.drain(5_000).isEmpty())
    }

    @Test fun namedRandomAddressNeedsMoreThanOneSightingOverTheConfirmSpan() {
        val a = CollectionAggregator(confirmSpanMillis = 60_000)
        val s = sighting(address = "7A:00:00:00:00:01", name = "Phone", kind = AddressKind.RANDOM)
        a.onSighting(s, 0)
        assertTrue(a.drain(1_000).isEmpty())
        a.onSighting(s, 59_999)
        assertTrue("span just under the limit", a.drain(60_000).isEmpty())
        a.onSighting(s, 60_000)
        val out = a.drain(61_000)
        assertEquals(1, out.size)
        assertEquals(3, out[0].count)
        assertEquals(0L, out[0].firstMillis)
    }

    @Test fun oneSightingNeverConfirms() {
        val a = CollectionAggregator(confirmSpanMillis = 0)
        a.onSighting(sighting(address = "7A:00:00:00:00:01", name = "Phone", kind = AddressKind.RANDOM), 5_000)
        assertTrue(a.drain(6_000).isEmpty())
    }

    @Test fun confirmedRandomAddressKeepsReportingAfterTheFirstFlush() {
        val a = CollectionAggregator(confirmSpanMillis = 10_000)
        val s = sighting(address = "7A:00:00:00:00:01", name = "Phone", kind = AddressKind.RANDOM)
        a.onSighting(s, 0); a.onSighting(s, 10_000)
        assertEquals(1, a.drain(11_000).size)
        a.onSighting(s, 12_000)
        val out = a.drain(13_000)
        assertEquals(1, out.size)
        assertEquals(1, out[0].count)
    }

    @Test fun unconfirmedRandomAddressIsForgottenAfterItExpires() {
        val a = CollectionAggregator(confirmSpanMillis = 60_000, pendingExpireMillis = 5 * 60_000)
        val s = sighting(address = "7A:00:00:00:00:01", name = "Phone", kind = AddressKind.RANDOM)
        a.onSighting(s, 0)
        a.drain(6 * 60_000)
        a.onSighting(s, 6 * 60_000 + 1) // starts over: span is 0, not 6 minutes
        assertTrue(a.drain(6 * 60_000 + 2).isEmpty())
    }

    @Test fun unnamedRandomAddressesJoinOneGroupPerType() {
        val a = CollectionAggregator()
        for (i in 1..50) a.onSighting(sighting(address = "7A:00:00:00:00:%02X".format(i), type = "Apple device", kind = AddressKind.RANDOM), i * 100L)
        a.onSighting(sighting(address = "7A:00:00:00:00:01", type = "Apple device", kind = AddressKind.RANDOM), 9_000) // same address again
        a.onSighting(sighting(address = "6B:00:00:00:00:01", type = "Tracker tag", kind = AddressKind.RANDOM), 9_500)
        val out = a.drain(10_000)
        assertEquals(2, out.size)
        val apple = out.first { it.address == CollectionGroups.keyFor("Apple device", null) }
        assertEquals(51, apple.count)
        assertEquals(50, apple.members)
        assertEquals("Apple device (rotating address)", apple.title)
        assertNull(apple.name)
        assertTrue(CollectionGroups.isGroup(apple.address))
    }

    @Test fun groupFallsBackToVendorAndUnrecognisedRandomIsDropped() {
        val a = CollectionAggregator()
        a.onSighting(sighting(address = "7A:00:00:00:00:01", vendor = "Acme", kind = AddressKind.RANDOM), 1)
        a.onSighting(sighting(address = "7A:00:00:00:00:02", kind = AddressKind.RANDOM), 2)
        val out = a.drain(3)
        assertEquals(1, out.size)
        assertEquals("group:acme", out[0].address)
        assertEquals(1L, a.held)
    }

    @Test fun unrecognisedStableAddressIsStillKept() {
        val a = CollectionAggregator()
        a.onSighting(sighting(address = "00:11:22:33:44:55"), 1)
        assertEquals(1, a.drain(2).size)
    }

    @Test fun flushIsThrottled() {
        val a = CollectionAggregator()
        assertFalse(a.shouldFlush(0, 30_000))
        a.onSighting(sighting(), 0)
        assertTrue("first flush is allowed at once", a.shouldFlush(0, 30_000))
        a.drain(0)
        a.onSighting(sighting(), 1_000)
        assertFalse(a.shouldFlush(29_999, 30_000))
        assertTrue(a.shouldFlush(30_000, 30_000))
    }

    @Test fun memoryIsBounded() {
        val a = CollectionAggregator(maxDirty = 10, maxPending = 5)
        for (i in 0 until 100) a.onSighting(sighting(address = "00:11:22:33:%02X:%02X".format(i / 256, i % 256)), i.toLong())
        assertEquals(10, a.drain(1_000).size)
        for (i in 0 until 100) a.onSighting(sighting(address = "7A:00:00:00:%02X:%02X".format(i / 256, i % 256), name = "P", kind = AddressKind.RANDOM), i.toLong())
        a.drain(2_000)
        assertTrue(a.drain(3_000).isEmpty())
    }

    @Test fun cluesAndLatestNonNullFieldsAreKept() {
        val a = CollectionAggregator()
        a.onSighting(sighting(type = "Headphones / earbuds", mfr = "004c:1005", services = "180f"), 1)
        a.onSighting(sighting(), 2)
        val d = a.drain(3)[0]
        assertEquals("Headphones / earbuds", d.type)
        assertEquals("004c:1005", d.clueMfr)
        assertEquals("180f", d.clueServices)
    }
}

class CollectionMergeTest {
    private fun delta(
        address: String = "AA:BB:CC:DD:EE:01",
        first: Long = 1_000, last: Long = 2_000, count: Int = 3,
        min: Int = -80, max: Int = -50, name: String? = null, title: String? = null, type: String? = null,
        vendor: String? = null, model: String? = null, members: Int = 0,
    ) = CollectionDelta(address, name, title, vendor, type, model, "PUBLIC", null, null, first, last, min, max, count, members)

    @Test fun newRecordTakesTheDelta() {
        val r = CollectionMerge.apply(null, delta(type = "Headphones / earbuds", title = "Buds", vendor = "Acme"), sameDay)
        assertEquals(1, r.visits); assertEquals(1, r.daysSeen); assertEquals(3, r.sightings)
        assertEquals(DeviceCategory.AUDIO.name, r.category)
        assertEquals("Buds", r.title); assertEquals("Acme", r.vendor)
        assertFalse(r.favorite); assertNull(r.notes)
    }

    @Test fun newRecordSpanningMidnightCountsTwoDays() {
        val r = CollectionMerge.apply(null, delta(first = 0, last = DAY), { it / DAY })
        assertEquals(2, r.daysSeen)
    }

    @Test fun updateKeepsNotesFavoriteAndEarliestFirstSeen() {
        val old = CollectionMerge.apply(null, delta(first = 1_000, last = 2_000), sameDay).copy(notes = "my keys", favorite = true, readName = "Read")
        val r = CollectionMerge.apply(old, delta(first = 3_000, last = 4_000, count = 2, min = -95, max = -30, name = "Tag"), sameDay)
        assertEquals("my keys", r.notes); assertTrue(r.favorite); assertEquals("Read", r.readName)
        assertEquals(1_000L, r.firstSeenMillis); assertEquals(4_000L, r.lastSeenMillis)
        assertEquals(-95, r.minRssi); assertEquals(-30, r.maxRssi)
        assertEquals(5, r.sightings); assertEquals("Tag", r.name)
        assertEquals(1, r.visits)
    }

    @Test fun visitStartsAfterTheGap() {
        val old = CollectionMerge.apply(null, delta(first = 0, last = 1_000), sameDay)
        val soon = CollectionMerge.apply(old, delta(first = 1_000 + SeenHistory.VISIT_GAP_MILLIS, last = 1_000 + SeenHistory.VISIT_GAP_MILLIS), sameDay)
        assertEquals(1, soon.visits)
        val later = CollectionMerge.apply(old, delta(first = 1_001 + SeenHistory.VISIT_GAP_MILLIS, last = 1_001 + SeenHistory.VISIT_GAP_MILLIS), sameDay)
        assertEquals(2, later.visits)
    }

    @Test fun daysSeenCountsOnlyNewLocalDays() {
        val dayOf = { t: Long -> t / DAY }
        val old = CollectionMerge.apply(null, delta(first = 10, last = 20), dayOf)
        val sameDayAgain = CollectionMerge.apply(old, delta(first = 30, last = 40), dayOf)
        assertEquals(1, sameDayAgain.daysSeen)
        val next = CollectionMerge.apply(sameDayAgain, delta(first = DAY + 5, last = DAY + 6), dayOf)
        assertEquals(2, next.daysSeen)
        val outOfOrder = CollectionMerge.apply(next, delta(first = 50, last = 60), dayOf)
        assertEquals("an older batch does not add a day", 2, outOfOrder.daysSeen)
    }

    @Test fun betterIdentificationReplacesAndMissingOneKeepsTheOld() {
        val old = CollectionMerge.apply(null, delta(type = "Headphones / earbuds", title = "Buds"), sameDay)
        val none = CollectionMerge.apply(old, delta(), sameDay)
        assertEquals("Headphones / earbuds", none.type); assertEquals("Buds", none.title)
        val better = CollectionMerge.apply(old, delta(type = "Smart watch", title = "Watch"), sameDay)
        assertEquals("Smart watch", better.type)
        assertEquals(DeviceCategory.WEARABLES.name, better.category)
    }

    @Test fun groupPeakIsTheLargestBatch() {
        val g = CollectionGroups.PREFIX + "apple device"
        val a = CollectionMerge.apply(null, delta(address = g, members = 7), sameDay)
        val b = CollectionMerge.apply(a, delta(address = g, members = 3), sameDay)
        val c = CollectionMerge.apply(b, delta(address = g, members = 12), sameDay)
        assertEquals(7, b.peakAtOnce); assertEquals(12, c.peakAtOnce)
        assertTrue(c.isGroup)
    }

    @Test fun dayNumberUsesTheZoneOffsetAndFloorsBeforeTheEpoch() {
        val hour = 3_600_000L
        assertEquals(0L, CollectionMerge.dayNumber(DAY - 1, 0))
        assertEquals(1L, CollectionMerge.dayNumber(DAY - 1, hour))
        assertEquals(-1L, CollectionMerge.dayNumber(-1, 0))
        assertEquals(-1L, CollectionMerge.dayNumber(hour, -5 * hour))
    }
}

class CollectionRetentionTest {
    private fun row(a: String, last: Long, fav: Boolean = false) = CollectionRetention.Row(a, fav, last)

    @Test fun underTheCapNothingIsDeleted() {
        assertTrue(CollectionRetention.toPrune(listOf(row("a", 1), row("b", 2)), 5, null, 100).isEmpty())
    }

    @Test fun leastRecentlySeenGoFirst() {
        val rows = (1..6).map { row("d$it", it.toLong()) }
        assertEquals(setOf("d1", "d2"), CollectionRetention.toPrune(rows, 4, null, 100).toSet())
    }

    @Test fun favoritesAreNeverDeletedAndTakeUpRoom() {
        val rows = listOf(row("old-fav", 1, fav = true), row("a", 2), row("b", 3), row("c", 4))
        // cap 3: the favorite uses one slot, so the two newest others stay.
        assertEquals(listOf("a"), CollectionRetention.toPrune(rows, 3, null, 100))
    }

    @Test fun favoritesOverTheCapStillSurviveAndOthersGo() {
        val rows = listOf(row("f1", 1, true), row("f2", 2, true), row("a", 3))
        assertEquals(listOf("a"), CollectionRetention.toPrune(rows, 1, null, 100))
    }

    @Test fun ageLimitSkipsFavoritesAndIsInclusiveOfTheBoundary() {
        val rows = listOf(row("old", 0), row("old-fav", 0, true), row("edge", 50), row("new", 100))
        assertEquals(listOf("old"), CollectionRetention.toPrune(rows, 100, 99, 100))
        assertEquals("exactly at the limit is kept", listOf("old"), CollectionRetention.toPrune(rows, 100, 50, 100))
        assertEquals(setOf("old", "edge"), CollectionRetention.toPrune(rows, 100, 49, 100).toSet())
    }

    @Test fun ageAndCapDoNotDeleteTheSameRowTwice() {
        val rows = listOf(row("a", 0), row("b", 90), row("c", 95))
        val out = CollectionRetention.toPrune(rows, 1, 50, 100)
        assertEquals(listOf("a", "b"), out)
    }
}

class CollectionCluesTest {
    @Test fun manufacturerRoundTrip() {
        val enc = CollectionClues.encodeMfr(mapOf(0x004C to "1005AABB", 0x0006 to "0109"))
        assertEquals("0006:0109;004c:1005aabb", enc)
        assertEquals(mapOf(0x0006 to "0109", 0x004C to "1005aabb"), CollectionClues.decodeMfr(enc))
    }

    @Test fun manufacturerKeepsAtMostThreeAndEmptyIsNull() {
        val enc = CollectionClues.encodeMfr((1..6).associateWith { "aa" })
        assertEquals(3, CollectionClues.decodeMfr(enc).size)
        assertNull(CollectionClues.encodeMfr(emptyMap()))
        assertTrue(CollectionClues.decodeMfr(null).isEmpty())
    }

    @Test fun malformedManufacturerPartsAreSkipped() {
        assertEquals(mapOf(0x004C to "10"), CollectionClues.decodeMfr("zz:10;nocolon;004c:10;004d:XYZ;:"))
    }

    @Test fun servicesRoundTripDedupeAndLimit() {
        val enc = CollectionClues.encodeServices(listOf("180F", "180f", " fe9f ", "", "a,b"))
        assertEquals("180f,fe9f", enc)
        assertEquals(listOf("180f", "fe9f"), CollectionClues.decodeServices(enc))
        assertEquals(8, CollectionClues.decodeServices(CollectionClues.encodeServices((1..20).map { "%04x".format(it) })).size)
        assertNull(CollectionClues.encodeServices(emptyList()))
        assertTrue(CollectionClues.decodeServices("").isEmpty())
    }
}

class CollectionReidentifyTest {
    private fun rec(address: String, type: String? = null, title: String? = null) = CollectionMerge.apply(
        null,
        CollectionDelta(address, null, title, null, type, null, "PUBLIC", "004c:10", null, 1, 2, -60, -50, 1, 0),
        sameDay,
    )

    @Test fun onlyChangedRecordsAreReturnedAndYoursAreKept() {
        val a = rec("AA:00:00:00:00:01").copy(notes = "mine", favorite = true)
        val b = rec("AA:00:00:00:00:02", type = "Smart watch", title = "Watch")
        val out = CollectionReidentify.changed(listOf(a, b)) { r ->
            if (r.address.endsWith("01")) IdentityFields("Acme", "Headphones / earbuds", "Buds X", "Buds X") else IdentityFields(null, "Smart watch", null, "Watch")
        }
        assertEquals(1, out.size)
        val c = out[0]
        assertEquals("Buds X", c.title); assertEquals("Acme", c.vendor)
        assertEquals(DeviceCategory.AUDIO.name, c.category)
        assertEquals("mine", c.notes); assertTrue(c.favorite)
        assertEquals(a.firstSeenMillis, c.firstSeenMillis)
    }

    @Test fun anUnknownResultNeverEraseAnExistingType() {
        val a = rec("AA:00:00:00:00:01", type = "Smart watch", title = "Watch")
        assertTrue(CollectionReidentify.changed(listOf(a)) { IdentityFields(null, null, null, null) }.isEmpty())
        assertTrue(CollectionReidentify.changed(listOf(a)) { null }.isEmpty())
    }

    @Test fun groupRowsAreSkipped() {
        val g = rec(CollectionGroups.PREFIX + "apple device")
        assertTrue(CollectionReidentify.changed(listOf(g)) { IdentityFields("X", "Y", "Z", "Z") }.isEmpty())
    }
}
