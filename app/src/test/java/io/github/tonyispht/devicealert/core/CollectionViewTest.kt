package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private fun rec(
    address: String,
    name: String? = null,
    readName: String? = null,
    title: String? = null,
    type: String? = null,
    vendor: String? = null,
    model: String? = null,
    notes: String? = null,
    first: Long = 1_000,
    last: Long = 2_000,
    days: Int = 1,
    sightings: Int = 1,
    maxRssi: Int = -60,
    favorite: Boolean = false,
) = CollectionRecord(
    address, name, readName, model, title, vendor, type, DeviceCategory.of(type)?.name, "PUBLIC",
    first, last, -90, maxRssi, 1, days, sightings, 0, null, null, notes, favorite,
)

private val nameOf = { r: CollectionRecord -> CollectionView.displayName(r, null) }

class CollectionViewTest {
    private val buds = rec("AA:00:00:00:00:01", name = "Buds X", type = "Headphones / earbuds", vendor = "Acme", first = 3_000, last = 9_000, days = 5, sightings = 50, maxRssi = -40, favorite = true)
    private val watch = rec("AA:00:00:00:00:02", name = "Watch", type = "Smart watch", vendor = "Zed", first = 5_000, last = 7_000, days = 2, sightings = 80, maxRssi = -70)
    private val mystery = rec("AA:00:00:00:00:03", first = 1_000, last = 1_500, days = 9, sightings = 5, maxRssi = -55, notes = "found in the garage")
    private val group = rec(CollectionGroups.PREFIX + "apple device", title = "Apple device (rotating address)", type = "Apple device", first = 100, last = 10_000, days = 7, sightings = 900, maxRssi = -45)
    private val all = listOf(buds, watch, mystery, group)
    private val ids = mapOf(buds.address to "buds", watch.address to "watch", mystery.address to "mystery", group.address to "group")

    private fun run(f: CollectionFilter = CollectionFilter(), s: CollectionSort = CollectionSort.NEWEST, names: (CollectionRecord) -> String = nameOf) =
        CollectionView.apply(all, f, s, names).map { ids.getValue(it.address) }

    @Test fun sortNewestIsByFirstSeen() = assertEquals(listOf("watch", "buds", "mystery", "group"), run(s = CollectionSort.NEWEST))

    @Test fun sortLastSeen() = assertEquals(listOf("group", "buds", "watch", "mystery"), run(s = CollectionSort.LAST_SEEN))

    @Test fun sortMostSeenUsesDaysThenSightings() {
        assertEquals(listOf("mystery", "group", "buds", "watch"), run(s = CollectionSort.MOST_SEEN))
        val tie = listOf(rec("AA:00:00:00:00:0A", days = 3, sightings = 10), rec("AA:00:00:00:00:0B", days = 3, sightings = 20))
        assertEquals(listOf("AA:00:00:00:00:0B", "AA:00:00:00:00:0A"), CollectionView.apply(tie, CollectionFilter(), CollectionSort.MOST_SEEN, nameOf).map { it.address })
    }

    @Test fun sortStrongestIsHighestRssiFirst() = assertEquals(listOf("buds", "group", "mystery", "watch"), run(s = CollectionSort.STRONGEST))

    @Test fun sortNameIsCaseInsensitiveWithUnnamedLast() {
        val custom = { r: CollectionRecord -> if (r.address == watch.address) "apple watch" else nameOf(r) }
        // names: "Buds X", "apple watch", "" (mystery), "Apple device (rotating address)"
        assertEquals(listOf("group", "watch", "buds", "mystery"), run(s = CollectionSort.NAME, names = custom))
    }

    @Test fun sortIsStableAcrossTiesByAddress() {
        val a = rec("AA:00:00:00:00:02"); val b = rec("AA:00:00:00:00:01")
        assertEquals(listOf("AA:00:00:00:00:01", "AA:00:00:00:00:02"), CollectionView.apply(listOf(a, b), CollectionFilter(), CollectionSort.LAST_SEEN, nameOf).map { it.address })
    }

    @Test fun filterByCategoryTypeVendorAndFavorites() {
        assertEquals(listOf("buds"), run(CollectionFilter(category = DeviceCategory.AUDIO.name)))
        assertEquals(listOf("watch"), run(CollectionFilter(type = "smart watch")))
        assertEquals(listOf("buds"), run(CollectionFilter(vendor = "ACME")))
        assertEquals(listOf("buds"), run(CollectionFilter(favoritesOnly = true)))
        assertTrue(run(CollectionFilter(category = DeviceCategory.AUDIO.name, vendor = "Zed")).isEmpty())
    }

    @Test fun groupRowsCanBeHidden() {
        assertTrue("group" in run())
        assertFalse("group" in run(CollectionFilter(showGroups = false)))
    }

    @Test fun searchMatchesNameTypeVendorNotesAddressAndCategory() {
        assertEquals(listOf("buds"), run(CollectionFilter(query = "buds")))
        assertEquals(listOf("watch"), run(CollectionFilter(query = "ZED")))
        assertEquals(listOf("mystery"), run(CollectionFilter(query = "garage")))
        assertEquals(listOf("mystery"), run(CollectionFilter(query = "aa0000000003")))
        assertEquals(listOf("mystery"), run(CollectionFilter(query = "00:00:03")))
        assertEquals(listOf("buds"), run(CollectionFilter(query = "audio")))
    }

    @Test fun everyWordMustMatchAndBlankQueryMatchesAll() {
        assertEquals(listOf("buds"), run(CollectionFilter(query = "acme  headphones")))
        assertTrue(run(CollectionFilter(query = "acme watch")).isEmpty())
        assertEquals(4, run(CollectionFilter(query = "   ")).size)
    }

    @Test fun searchSeesYourOwnName() {
        val custom = { r: CollectionRecord -> if (r.address == mystery.address) "Dad's drone" else nameOf(r) }
        assertEquals(listOf("mystery"), run(CollectionFilter(query = "drone"), names = custom))
    }

    @Test fun displayNamePrefersYourNameThenReadThenAdvertised() {
        val r = rec("AA:00:00:00:00:09", name = "adv", readName = "read", title = "Title", type = "Type")
        assertEquals("mine", CollectionView.displayName(r, "mine"))
        assertEquals("read", CollectionView.displayName(r, " "))
        assertEquals("adv", CollectionView.displayName(r.copy(readName = null), null))
        assertEquals("Title", CollectionView.displayName(r.copy(readName = null, name = null), null))
        assertEquals("Type", CollectionView.displayName(r.copy(readName = null, name = null, title = null), null))
        assertEquals("", CollectionView.displayName(rec("AA:00:00:00:00:09"), null))
    }

    @Test fun optionsAreCountedCaseInsensitivelyMostCommonFirst() {
        val rs = listOf(rec("1", type = "Smart watch"), rec("2", type = "smart watch"), rec("3", type = "Headphones / earbuds"), rec("4"))
        val t = CollectionView.typeOptions(rs)
        assertEquals(listOf("Smart watch" to 2, "Headphones / earbuds" to 1), t.map { it.value to it.count })
        assertEquals(listOf(DeviceCategory.AUDIO to 1, DeviceCategory.WEARABLES to 2).sortedBy { it.first.ordinal }, CollectionView.categoryOptions(rs))
    }

    @Test fun filterActiveFlag() {
        assertFalse(CollectionFilter().active)
        assertTrue(CollectionFilter(query = "x").active)
        assertTrue(CollectionFilter(showGroups = false).active)
    }
}

class CollectionStatsTest {
    private val now = 100L * 24 * 60 * 60 * 1000
    private val known = listOf("Headphones / earbuds", "Smart watch", "Tracker tag", "Smart lock", "Smart watch", "-", " ")

    @Test fun totalsWeekAndCategories() {
        val rs = listOf(
            rec("A1", type = "Headphones / earbuds", first = now - 1_000),
            rec("A2", type = "Smart watch", first = now - CollectionStats.WEEK_MILLIS),
            rec("A3", type = "Smart watch", first = now - CollectionStats.WEEK_MILLIS + 1),
            rec("A4"),
            rec(CollectionGroups.PREFIX + "apple device", type = "Apple device", first = now),
        )
        val s = CollectionStats.compute(rs, known, now)
        assertEquals(4, s.total); assertEquals(1, s.groups)
        assertEquals("exactly one week old is not new this week", 2, s.newThisWeek)
        assertEquals(listOf<Pair<DeviceCategory?, Int>>(DeviceCategory.WEARABLES to 2, DeviceCategory.AUDIO to 1, null to 1), s.byCategory)
    }

    @Test fun typesCollectedAgainstTheDatabaseChecklist() {
        val rs = listOf(rec("A1", type = "smart WATCH"), rec("A2", type = "Smart watch"), rec("A3", type = "Teapot"), rec(CollectionGroups.PREFIX + "x", type = "Tracker tag"))
        val s = CollectionStats.compute(rs, known, now)
        assertEquals(4, s.typesKnown)
        assertEquals("a group row counts its type as collected", 2, s.typesCollected)
        assertEquals(1, s.otherTypes)
        val flat = s.checklist.flatMap { g -> g.items.map { it.type to it.collected } }.toMap()
        assertEquals(true, flat["Smart watch"]); assertEquals(true, flat["Tracker tag"])
        assertEquals(false, flat["Headphones / earbuds"]); assertEquals(false, flat["Smart lock"])
        assertEquals(4, s.checklist.sumOf { it.items.size })
    }

    @Test fun checklistListsCollectedFirstWithinACategoryAndFollowsCategoryOrder() {
        val s = CollectionStats.compute(listOf(rec("A1", type = "Smart lock")), listOf("Smart camera", "Smart lock", "Doorbell"), now)
        val sec = s.checklist.first { it.category == DeviceCategory.SECURITY }
        assertEquals("Smart lock", sec.items.first().type)
        assertEquals(1, sec.collected)
        assertEquals(s.checklist.map { it.category.ordinal }, s.checklist.map { it.category.ordinal }.sorted())
    }

    @Test fun emptyCollection() {
        val s = CollectionStats.compute(emptyList(), known, now)
        assertEquals(0, s.total); assertEquals(0, s.typesCollected); assertEquals(4, s.typesKnown)
        assertTrue(s.byCategory.isEmpty())
    }
}
