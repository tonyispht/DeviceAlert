package io.github.tonyispht.devicealert.update

import io.github.tonyispht.devicealert.core.Backup
import io.github.tonyispht.devicealert.core.DeviceNames
import io.github.tonyispht.devicealert.core.MatchType
import io.github.tonyispht.devicealert.core.WatchEntry
import io.github.tonyispht.devicealert.core.WatchListExport
import io.github.tonyispht.devicealert.core.WatchListImport

import io.github.tonyispht.devicealert.core.AppVersion
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateLogicTest {
    @get:Rule val folder = TemporaryFolder()

    private val base = "https://github.com/tonyispht/DeviceAlert/releases/download"

    private fun release(tag: String, pre: Boolean = false, draft: Boolean = false, asset: String = "DeviceAlert-${tag.removePrefix("v")}.apk", digest: String? = "sha256:ABCD", url: String? = null) = """
        {"tag_name":"$tag","draft":$draft,"prerelease":$pre,"body":"notes for $tag","assets":[
          {"name":"$asset","size":1000,"digest":${if (digest == null) "null" else "\"$digest\""},
           "browser_download_url":"${url ?: "$base/$tag/$asset"}"}]}
    """.trimIndent()

    @Test fun versionOrdering() {
        assertTrue(AppVersion.isNewer("v0.2.1", "0.2.0"))
        assertTrue(AppVersion.isNewer("0.10.0", "0.9.9"))
        assertFalse(AppVersion.isNewer("0.2.0", "0.2.0"))
        assertFalse(AppVersion.isNewer("v0.1.9", "0.2.0"))
        assertTrue(AppVersion.isNewer("1.0", "0.9.9"))
        assertFalse(AppVersion.isNewer("not-a-version", "0.2.0"))
    }

    @Test fun picksNewestAndLowercasesDigest() {
        val json = "[" + release("v0.2.1") + "," + release("v0.3.0") + "," + release("v0.2.0") + "]"
        val u = ReleaseParser.newestUpdate(json, "0.2.0", includePrereleases = true)
        assertNotNull(u)
        assertEquals("0.3.0", u!!.versionName)
        assertEquals("abcd", u.sha256)
    }

    @Test fun upToDateGivesNull() {
        assertNull(ReleaseParser.newestUpdate("[" + release("v0.2.0") + "]", "0.2.0", true))
    }

    @Test fun skipsDraftsAndHonoursPrereleaseSetting() {
        val json = "[" + release("v0.3.0", draft = true) + "," + release("v0.2.5", pre = true) + "]"
        assertNull(ReleaseParser.newestUpdate(json, "0.2.0", includePrereleases = false))
        assertEquals("0.2.5", ReleaseParser.newestUpdate(json, "0.2.0", includePrereleases = true)?.versionName)
    }

    @Test fun ignoresReleasesWithoutApkOrWithForeignUrls() {
        assertNull(ReleaseParser.newestUpdate("[" + release("v0.3.0", asset = "notes.txt") + "]", "0.2.0", true))
        assertNull(ReleaseParser.newestUpdate("[" + release("v0.3.0", url = "https://evil.example/x.apk") + "]", "0.2.0", true))
    }

    @Test fun missingDigestIsNullAndBadJsonIsNull() {
        assertNull(ReleaseParser.newestUpdate("[" + release("v0.3.0", digest = null) + "]", "0.2.0", true)?.sha256)
        assertNull(ReleaseParser.newestUpdate("not json", "0.2.0", true))
    }

    @Test fun downloadUrlAndHostAllowlist() {
        assertTrue(UpdateConfig.isAllowedDownloadUrl("$base/v1/a.apk"))
        assertFalse(UpdateConfig.isAllowedDownloadUrl("http://github.com/tonyispht/DeviceAlert/releases/download/v1/a.apk"))
        assertFalse(UpdateConfig.isAllowedDownloadUrl("$base/../../evil.apk"))
        assertTrue(UpdateConfig.isAllowedFinalHost("objects.githubusercontent.com"))
        assertFalse(UpdateConfig.isAllowedFinalHost("evil.example"))
        assertFalse(UpdateConfig.isAllowedFinalHost("githubusercontent.com.evil.example"))
    }

    @Test fun sha256OfKnownBytes() {
        val f = File(folder.root, "x").apply { writeText("abc") }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Sha256.hex(f))
    }

    @Test fun autoCheckRule() {
        val day = AutoUpdateCheck.INTERVAL_MILLIS
        assertFalse(AutoUpdateCheck.isDue(false, 0, 1_000))
        assertTrue(AutoUpdateCheck.isDue(true, 0, 1_000))
        assertFalse(AutoUpdateCheck.isDue(true, 1_000, 1_000 + day - 1))
        assertTrue(AutoUpdateCheck.isDue(true, 1_000, 1_000 + day))
        assertTrue(AutoUpdateCheck.isDue(true, 5_000, 1_000)) // clock went backwards
    }
}

class FlashSpecTest {
    @Test fun flashDurationIsClamped() {
        assertEquals(5, io.github.tonyispht.devicealert.flash.FlashSpec.seconds(1))
        assertEquals(10, io.github.tonyispht.devicealert.flash.FlashSpec.seconds(10))
        assertEquals(30, io.github.tonyispht.devicealert.flash.FlashSpec.seconds(120))
    }
}

class GeigerAndSortTest {
    private data class D(val id: String, val rssi: Int, val first: Long, val name: String?)
    private val a = D("a", -80, 1, "Zed")
    private val b = D("b", -50, 3, null)
    private val c = D("c", -65, 2, "alpha")
    private fun sort(mode: io.github.tonyispht.devicealert.core.NearbySortMode) =
        io.github.tonyispht.devicealert.core.NearbyOrder.sort(listOf(a, b, c), mode, { it.rssi }, { it.first }, { it.name }, { it.id }).map { it.id }

    @Test fun sortModes() {
        assertEquals(listOf("b", "c", "a"), sort(io.github.tonyispht.devicealert.core.NearbySortMode.SIGNAL))
        assertEquals(listOf("b", "c", "a"), sort(io.github.tonyispht.devicealert.core.NearbySortMode.NEWEST))
        assertEquals(listOf("c", "a", "b"), sort(io.github.tonyispht.devicealert.core.NearbySortMode.NAME)) // unnamed last
    }

    @Test fun strengthAndRate() {
        val g = io.github.tonyispht.devicealert.core.GeigerModel
        assertEquals(0f, g.strength(-120.0)); assertEquals(1f, g.strength(-30.0)); assertEquals(0.5f, g.strength(-70.0), 0.001f)
        assertTrue(g.clicksPerSecond(1f) > g.clicksPerSecond(0.5f))
        assertTrue(g.clicksPerSecond(0f) in 0.5f..1.5f)
    }

    @Test fun intervalIsBoundedAndShorterWhenFaster() {
        val g = io.github.tonyispht.devicealert.core.GeigerModel
        assertEquals(1_000.0, g.intervalMillis(1f, (1.0 / Math.E).toFloat()).toDouble(), 5.0)
        assertTrue(g.intervalMillis(24f, 0.0001f) <= 2_500L)
        assertTrue(g.intervalMillis(24f, 0.99f) >= 15L)
        assertTrue(g.intervalMillis(24f, 0.5f) < g.intervalMillis(1f, 0.5f))
    }

    @Test fun smoothingAndTrend() {
        val g = io.github.tonyispht.devicealert.core.GeigerModel
        assertEquals(-60.0, g.smooth(null, -60), 0.0001)
        assertEquals(-60.0 + 0.35 * -20.0, g.smooth(-60.0, -80), 0.0001)
        assertEquals(0f, g.trend(listOf(0.5f, 0.6f)))
        assertTrue(g.trend(List(6) { 0.2f } + List(6) { 0.6f }) > 0.3f)
        assertTrue(g.trend(List(6) { 0.6f } + List(6) { 0.2f }) < -0.3f)
        assertEquals(4, g.heat(0.9f)); assertEquals(0, g.heat(0.1f))
    }

    @Test fun clickWavIsValid() {
        val bytes = io.github.tonyispht.devicealert.core.ClickWav.bytes()
        assertEquals("RIFF", String(bytes, 0, 4)); assertEquals("WAVE", String(bytes, 8, 4)); assertEquals("data", String(bytes, 36, 4))
        assertEquals(44 + 280 * 2, bytes.size)
    }
}

class DeviceDatabaseTest {
    private val dir = java.io.File("src/main/assets/devicedb")
    private val identifier by lazy {
        io.github.tonyispht.devicealert.core.devicedb.DeviceIdentifier.fromData(
            java.io.File(dir, "oui.bin").readBytes(),
            java.io.File(dir, "companies.tsv").readText(),
            java.io.File(dir, "services.tsv").readText(),
            java.io.File(dir, "fingerprints.tsv").readText(),
            java.io.File(dir, "meta.txt").readText(),
        )
    }
    private fun ad(address: String, name: String? = null, mfg: Map<Int, String> = emptyMap(), uuids: List<String> = emptyList()) =
        io.github.tonyispht.devicealert.core.devicedb.AdvertisementInfo(address, name, mfg, uuids)

    @Test fun bundledFilesLoadWithPlausibleSizes() {
        assertTrue(identifier.meta["oui_ma_l"]!!.toInt() > 30_000)
        assertTrue(identifier.companyName(0x004c)!!.contains("Apple"))
        assertEquals("Heart Rate", identifier.serviceName("180d"))
    }

    @Test fun registeredAddressGivesVendor() {
        val id = identifier.identify(ad("00:25:DF:12:34:56"))
        assertEquals("Axon Enterprise, Inc.", id.vendor)
        assertEquals(io.github.tonyispht.devicealert.core.devicedb.AddressKind.PUBLIC, id.addressKind)
        assertEquals("Body camera / TASER", id.type) // from the vendor rule
    }

    @Test fun randomizedAddressHasNoVendor() {
        val id = identifier.identify(ad("4E:76:5D:D1:E9:8B")) // low bits of the first byte set
        assertEquals(io.github.tonyispht.devicealert.core.devicedb.AddressKind.RANDOM, id.addressKind)
        assertNull(id.vendor)
    }

    @Test fun advertisementDataBeatsAddress() {
        val findMy = identifier.identify(ad("5A:11:22:33:44:55", mfg = mapOf(0x004c to "1219040102030405")))
        assertEquals("Tracker tag", findMy.type)
        assertEquals(io.github.tonyispht.devicealert.core.devicedb.Confidence.LIKELY, findMy.confidence)
        assertTrue(findMy.vendor!!.contains("Apple"))
        val tile = identifier.identify(ad("5A:11:22:33:44:56", uuids = listOf("feed")))
        assertEquals("Tile tracker", tile.model)
    }

    @Test fun nameRuleAndNoMatch() {
        assertEquals("AirPods", identifier.identify(ad("5A:11:22:33:44:57", name = "Tony's AirPods Pro")).model)
        val nothing = identifier.identify(ad("5A:11:22:33:44:58"))
        assertNull(nothing.title)
        assertNull(nothing.type)
    }

    @Test fun rulesFileParses() {
        val rules = io.github.tonyispht.devicealert.core.devicedb.DeviceIdentifier.parseRules(java.io.File(dir, "fingerprints.tsv").readText())
        assertTrue(rules.size > 80)
        assertTrue(rules.all { it.type.isNotBlank() && it.pattern.isNotBlank() })
    }
}

class DeviceNamesTest {
    private val names = io.github.tonyispht.devicealert.core.DeviceNames()
    private val dn = io.github.tonyispht.devicealert.core.DeviceNames

    @Test fun addressNameWinsOverAdvertisedName() {
        val n = names.with(false, "A10 Pro", "Headphones").with(true, "4e-76-5d-d1-e9-8b", "Tony's A10")
        assertEquals("Tony's A10", n.find("4E:76:5D:D1:E9:8B", "A10 Pro")?.name)
        assertEquals("Headphones", n.find("11:22:33:44:55:66", "a10 pro")?.name) // case-insensitive, other address
        assertNull(n.find("11:22:33:44:55:66", "Other"))
        assertNull(n.find("11:22:33:44:55:66", null))
    }

    @Test fun replaceClearAndSanitize() {
        var n = names.with(true, "AA:BB:CC:DD:EE:FF", "First").with(true, "aabbccddeeff", "Second")
        assertEquals(1, n.entries.size)
        assertEquals("Second", n.entries[0].name)
        n = n.with(true, "AA:BB:CC:DD:EE:FF", "   ")
        assertEquals(0, n.entries.size)
        assertEquals("a b", dn.clean(" a\tb\n"))
        assertEquals(40, dn.clean("x".repeat(100)).length)
        assertEquals(0, names.with(true, "not a mac", "x").entries.size)
    }

    @Test fun serializeRoundTrip() {
        val n = names.with(true, "AA:BB:CC:DD:EE:FF", "Car keys").with(false, "R33-5056", "Radar tag")
        val back = dn.parse(n.serialize())
        assertEquals(n.entries, back.entries)
        assertEquals(0, dn.parse(null).entries.size)
        assertEquals(0, dn.parse("garbage\nA\tbad\tx\nZ\tk\tv").entries.size)
    }
}

class AppleGroupingTest {
    private fun d(addr: String, rssi: Int, seen: Long = 1000, apple: Boolean = true) =
        io.github.tonyispht.devicealert.scan.NearbyDevice(
            addr, null, rssi, seen, manufacturerHex = if (apple) mapOf(0x4C to "10") else emptyMap(),
        )
    private val kind = { x: io.github.tonyispht.devicealert.scan.NearbyDevice -> if (x.address.startsWith("7A")) "info" else "findmy" }
    private val g = io.github.tonyispht.devicealert.core.AppleGrouping

    @Test fun linksDifferentKindsWithSimilarSignal() {
        val r = g.group(listOf(d("7A:00:00:00:00:01", -53), d("CE:00:00:00:00:02", -53)), kind)
        assertEquals(listOf("CE:00:00:00:00:02"), r["7A:00:00:00:00:01"]?.map { it.address })
    }

    @Test fun doesNotLinkSameKindFarApartWeakOrNonApple() {
        assertEquals(0, g.group(listOf(d("7A:00:00:00:00:01", -53), d("7A:00:00:00:00:03", -53)), kind).size)
        assertEquals(0, g.group(listOf(d("7A:00:00:00:00:01", -53), d("CE:00:00:00:00:02", -70)), kind).size)
        assertEquals(0, g.group(listOf(d("7A:00:00:00:00:01", -90), d("CE:00:00:00:00:02", -90)), kind).size)
        assertEquals(0, g.group(listOf(d("7A:00:00:00:00:01", -53), d("CE:00:00:00:00:02", -53, apple = false)), kind).size)
        assertEquals(0, g.group(listOf(d("7A:00:00:00:00:01", -53, 1000), d("CE:00:00:00:00:02", -53, 9000)), kind).size)
        assertEquals(0, g.group(listOf(d("78:00:00:00:00:01", -53), d("CC:00:00:00:00:02", -53)), kind).size) // public addresses
    }
}

class RulesTrackerBackupTest {
    private fun obs(addr: String, rssi: Int = -50, title: String? = null, vendor: String? = null) =
        io.github.tonyispht.devicealert.core.Observation(addr, null, null, rssi, identityTitle = title, identityVendor = vendor)
    private fun rule(value: String, minRssi: Int? = null, id: Long = 1) = io.github.tonyispht.devicealert.core.WatchEntry(
        id = id, label = "R", matchType = io.github.tonyispht.devicealert.core.MatchType.DEVICE_RULE, matchValue = value, minRssi = minRssi,
    )
    private val M = io.github.tonyispht.devicealert.core.DeviceMatcher

    @Test fun ruleMatchesByTypeOrVendorAndSignal() {
        assertTrue(M.matches(rule("TYPE:Tile tracker"), obs("AA:BB:CC:DD:EE:01", title = "tile TRACKER")))
        assertFalse(M.matches(rule("TYPE:Tile tracker"), obs("AA:BB:CC:DD:EE:01", title = "Other")))
        assertFalse(M.matches(rule("TYPE:Tile tracker"), obs("AA:BB:CC:DD:EE:01")))
        assertTrue(M.matches(rule("VENDOR:Apple, Inc."), obs("AA:BB:CC:DD:EE:01", vendor = "Apple, Inc.")))
        assertFalse(M.matches(rule("TYPE:Tile tracker", minRssi = -60), obs("AA:BB:CC:DD:EE:01", rssi = -70, title = "Tile tracker")))
        assertFalse(M.matches(rule("garbage"), obs("AA:BB:CC:DD:EE:01", title = "garbage")))
    }

    @Test fun ruleValidationAndPlanning() {
        val v = io.github.tonyispht.devicealert.core.WatchEntryValidator
        val d = io.github.tonyispht.devicealert.core.WatchEntryDraft(label = "x", matchType = io.github.tonyispht.devicealert.core.MatchType.DEVICE_RULE, matchValue = "type: Tile tracker")
        val ok = v.validate(d, emptyList())
        assertEquals("TYPE:Tile tracker", ok.entry?.matchValue)
        assertTrue(io.github.tonyispht.devicealert.core.ValidationError.RULE_DUPLICATE in v.validate(d, listOf(ok.entry!!.copy(id = 5))).errors)
        assertTrue(io.github.tonyispht.devicealert.core.ValidationError.RULE_INVALID in v.validate(d.copy(matchValue = "Tile"), emptyList()).errors)
        val sp = io.github.tonyispht.devicealert.core.ScanPlanner
        assertTrue(sp.plan(listOf(ok.entry!!), screenOn = true) is io.github.tonyispht.devicealert.core.ScanPlan.Broad)
        assertTrue(sp.plan(listOf(ok.entry!!), screenOn = false) is io.github.tonyispht.devicealert.core.ScanPlan.None)
        assertTrue(sp.plan(emptyList(), screenOn = true) is io.github.tonyispht.devicealert.core.ScanPlan.None)
        assertTrue(sp.plan(emptyList(), screenOn = true, trackerWatch = true) is io.github.tonyispht.devicealert.core.ScanPlan.Broad)
        assertTrue(sp.plan(emptyList(), screenOn = false, trackerWatch = true) is io.github.tonyispht.devicealert.core.ScanPlan.None)
    }

    @Test fun ruleAlertsOncePerCooldownAcrossAddresses() {
        var now = 0L
        val clock = object : io.github.tonyispht.devicealert.core.Clock { override fun nowMillis() = now }
        val p = io.github.tonyispht.devicealert.core.DetectionProcessor(io.github.tonyispht.devicealert.core.PresenceTracker(clock), clock)
        p.setEntries(listOf(rule("TYPE:Tile tracker")))
        assertNotNull(p.process(obs("AA:BB:CC:DD:EE:01", title = "Tile tracker")))
        now += 1000
        assertNull(p.process(obs("AA:BB:CC:DD:EE:02", title = "Tile tracker"))) // new random address, same rule
    }

    @Test fun trackerWatchFlagsLongPresenceOnce() {
        val t = io.github.tonyispht.devicealert.core.TrackerWatch()
        var flagged = 0
        var now = 0L
        repeat(14) { if (t.onSighting("A", -60, now)) flagged++; now += 60_000 }
        assertEquals(1, flagged)
        assertTrue(t.isFlagged("A", now - 60_000))
    }

    @Test fun trackerWatchIgnoresWeakAndGaps() {
        val t = io.github.tonyispht.devicealert.core.TrackerWatch()
        var now = 0L
        repeat(14) { assertFalse(t.onSighting("W", -90, now)); now += 60_000 }
        val u = io.github.tonyispht.devicealert.core.TrackerWatch()
        now = 0L
        repeat(5) { u.onSighting("G", -60, now); now += 60_000 }
        now += 10 * 60_000 // gone for a long time: restarts
        repeat(5) { assertFalse(u.onSighting("G", -60, now)); now += 60_000 }
    }

    @Test fun groupingKeepsLinksWhileSignalWobbles() {
        fun d(a: String, r: Int, seen: Long = 1000) = io.github.tonyispht.devicealert.scan.NearbyDevice(a, null, r, seen, manufacturerHex = mapOf(0x4C to "10"))
        val kind = { x: io.github.tonyispht.devicealert.scan.NearbyDevice -> if (x.address.startsWith("7A")) "info" else "findmy" }
        val g = io.github.tonyispht.devicealert.core.AppleGrouping
        val first = g.group(listOf(d("7A:00:00:00:00:01", -53), d("CE:00:00:00:00:02", -53)), kind)
        val prev = first.mapValues { (_, v) -> v.map { it.address } }
        val wobbled = listOf(d("7A:00:00:00:00:01", -53), d("CE:00:00:00:00:02", -60))
        assertEquals(0, g.group(wobbled, kind).size) // fresh grouping would split them
        assertEquals(1, g.group(wobbled, kind, prev).size) // but the existing link holds
        assertEquals(0, g.group(listOf(d("7A:00:00:00:00:01", -53), d("CE:00:00:00:00:02", -75)), kind, prev).size)
    }

    @Test fun backupRoundTripAndRestorePlan() {
        val entries = listOf(
            WatchEntry(label = "Keys", matchType = MatchType.MAC, matchValue = "AA:BB:CC:DD:EE:FF", cooldownSeconds = 60, minRssi = -70, enabled = false),
            WatchEntry(label = "Tile", matchType = MatchType.DEVICE_RULE, matchValue = "TYPE:Tile tracker"),
            WatchEntry(label = "Bike", matchType = MatchType.NAME, matchValue = "BikeLock", nameContains = true, nameIgnoreCase = true),
        )
        val names = DeviceNames().with(true, "11:22:33:44:55:66", "Car").with(false, "A10", "Phones")
        val text = Backup.format(entries, names)
        assertTrue(Backup.isBackup(text))
        val back = Backup.parse(text)!!
        assertEquals(3, back.entries.size)
        assertEquals(entries[0].copy(id = 0), back.entries[0])
        assertEquals(entries[2], back.entries[2])
        assertEquals(names.entries, back.names.entries)
        val plan = Backup.plan(back, listOf(entries[0].copy(id = 9)))
        assertEquals(2, plan.entries.size)
        assertEquals(1, plan.duplicates)
        assertNull(Backup.parse("AA:BB:CC:DD:EE:FF"))
    }

    @Test fun exportImportKeepsRules() {
        val e = WatchEntry(label = "Tile", matchType = MatchType.DEVICE_RULE, matchValue = "TYPE:Tile tracker")
        val r = WatchListImport.parse(WatchListExport.format(listOf(e)), emptyList())
        assertEquals(1, r.entries.size)
        assertEquals(MatchType.DEVICE_RULE, r.entries[0].matchType)
        assertEquals("TYPE:Tile tracker", r.entries[0].matchValue)
    }

    @Test fun seenHistoryMergeAndFilter() {
        val h = io.github.tonyispht.devicealert.core.SeenHistory
        val a = h.merge(null, "AA:BB:CC:DD:EE:01", null, "Keys", -60, 1000)
        val b = h.merge(a, "AA:BB:CC:DD:EE:01", "Tag", null, -40, 2000)
        assertEquals(1, b.visits)
        assertEquals(-60, b.minRssi); assertEquals(-40, b.maxRssi); assertEquals("Tag", b.name); assertEquals("Keys", b.title)
        assertEquals(2, h.merge(b, "AA:BB:CC:DD:EE:01", null, null, -50, 2000 + h.VISIT_GAP_MILLIS + 1).visits)
        assertTrue(h.worthKeeping("78:00:00:00:00:01", null))   // public address
        assertFalse(h.worthKeeping("7A:00:00:00:00:01", null))  // random and unnamed
        assertTrue(h.worthKeeping("7A:00:00:00:00:01", "Name"))
    }
}

class FindMyIgnoreFilterTest {
    private val hex = { status: String -> mapOf(0x004C to "1219${status}0102") }

    @Test fun findMyStatusBitsGiveTheKind() {
        val f = io.github.tonyispht.devicealert.core.devicedb.FindMy
        assertEquals(io.github.tonyispht.devicealert.core.devicedb.FindMyKind.AIRTAG, f.classify(hex("04")))
        assertEquals(io.github.tonyispht.devicealert.core.devicedb.FindMyKind.CERTIFIED_ACCESSORY, f.classify(hex("08")))
        assertEquals(io.github.tonyispht.devicealert.core.devicedb.FindMyKind.HEADPHONES, f.classify(hex("0c")))
        assertEquals(io.github.tonyispht.devicealert.core.devicedb.FindMyKind.OTHER_APPLE, f.classify(hex("00")))
        assertEquals(io.github.tonyispht.devicealert.core.devicedb.FindMyKind.AIRTAG, f.classify(hex("44"))) // battery bits do not matter
        assertNull(f.classify(mapOf(0x004C to "1019040102")))   // Nearby Info, not Find My
        assertNull(f.classify(mapOf(0x0075 to "1219040102")))   // not Apple
    }

    @Test fun onlyAirTagLikeFindMyCountsAsTracker() {
        val id = io.github.tonyispht.devicealert.core.devicedb.DeviceIdentity(null, null, null, null, io.github.tonyispht.devicealert.core.devicedb.AddressKind.RANDOM, emptyList())
        val f = io.github.tonyispht.devicealert.core.devicedb.FindMy
        assertTrue(io.github.tonyispht.devicealert.core.TrackerWatch.isTracker(f.refine(id, hex("04"))))
        assertTrue(io.github.tonyispht.devicealert.core.TrackerWatch.isTracker(f.refine(id, hex("08"))))
        assertFalse(io.github.tonyispht.devicealert.core.TrackerWatch.isTracker(f.refine(id, hex("00"))))
        assertFalse(io.github.tonyispht.devicealert.core.TrackerWatch.isTracker(f.refine(id, hex("0c"))))
    }

    @Test fun ignoredDevicesPersistAndBackUp() {
        val ig = io.github.tonyispht.devicealert.core.IgnoredDevices().with("aa-bb-cc-dd-ee-ff", "My Tile").with("11:22:33:44:55:66", "")
        assertTrue(ig.contains("AA:BB:CC:DD:EE:FF"))
        assertFalse(ig.contains("AA:BB:CC:DD:EE:00"))
        assertEquals(ig.entries, io.github.tonyispht.devicealert.core.IgnoredDevices.parse(ig.serialize()).entries)
        assertFalse(ig.without("AA:BB:CC:DD:EE:FF").contains("AA:BB:CC:DD:EE:FF"))
        val text = io.github.tonyispht.devicealert.core.Backup.format(emptyList(), io.github.tonyispht.devicealert.core.DeviceNames(), ig)
        assertEquals(ig.entries, io.github.tonyispht.devicealert.core.Backup.parse(text)!!.ignored.entries)
        assertEquals(0, io.github.tonyispht.devicealert.core.IgnoredDevices.parse("junk\nI\tbad\tx").entries.size)
    }

    @Test fun ruleCompanyHintGivesScreenOffHardwareFilter() {
        val rule = io.github.tonyispht.devicealert.core.DeviceRule(false, "Tile tracker", 0x004C)
        assertEquals("TYPE:Tile tracker #co=004c", rule.encode())
        assertEquals(rule, io.github.tonyispht.devicealert.core.DeviceRule.parse(rule.encode()))
        assertEquals(io.github.tonyispht.devicealert.core.DeviceRule(true, "Apple, Inc."), io.github.tonyispht.devicealert.core.DeviceRule.parse("VENDOR:Apple, Inc."))
        val entry = io.github.tonyispht.devicealert.core.WatchEntry(label = "x", matchType = io.github.tonyispht.devicealert.core.MatchType.DEVICE_RULE, matchValue = rule.encode())
        assertTrue(io.github.tonyispht.devicealert.core.DeviceMatcher.matches(entry, io.github.tonyispht.devicealert.core.Observation("AA:BB:CC:DD:EE:01", null, null, -50, identityTitle = "Tile tracker")))
        val off = io.github.tonyispht.devicealert.core.ScanPlanner.plan(listOf(entry), screenOn = false)
        assertEquals(listOf(io.github.tonyispht.devicealert.core.FilterSpec(manufacturerId = 0x004C)), (off as io.github.tonyispht.devicealert.core.ScanPlan.Filtered).filters)
        assertTrue(io.github.tonyispht.devicealert.core.ScanPlanner.plan(listOf(entry), screenOn = true) is io.github.tonyispht.devicealert.core.ScanPlan.Broad)
    }

    @Test fun trackerScreenOffPlansHardwareFilters() {
        assertTrue(io.github.tonyispht.devicealert.core.ScanPlanner.plan(emptyList(), screenOn = false, trackerWatch = true) is io.github.tonyispht.devicealert.core.ScanPlan.None)
        val p = io.github.tonyispht.devicealert.core.ScanPlanner.plan(emptyList(), screenOn = false, trackerWatch = true, trackerScreenOff = true)
        assertEquals(io.github.tonyispht.devicealert.core.ScanPlanner.TRACKER_FILTERS.toSet(), (p as io.github.tonyispht.devicealert.core.ScanPlan.Filtered).filters.toSet())
        assertTrue(io.github.tonyispht.devicealert.core.ScanPlanner.plan(emptyList(), screenOn = true, trackerWatch = true, trackerScreenOff = true) is io.github.tonyispht.devicealert.core.ScanPlan.Broad)
    }

    @Test fun batteryPercent() {
        val b = io.github.tonyispht.devicealert.core.BatteryInfo
        assertEquals(75, b.percent(75, 100))
        assertEquals(50, b.percent(127, 254))
        assertNull(b.percent(-1, 100))
        assertNull(b.percent(10, 0))
    }
}

class DeviceCategoryTest {
    @Test fun typesGroupIntoCategories() {
        assertEquals(io.github.tonyispht.devicealert.core.DeviceCategory.TRACKERS, io.github.tonyispht.devicealert.core.DeviceCategory.of("Tracker tag"))
        assertEquals(io.github.tonyispht.devicealert.core.DeviceCategory.AUDIO, io.github.tonyispht.devicealert.core.DeviceCategory.of("Headphones / earbuds"))
        assertEquals(io.github.tonyispht.devicealert.core.DeviceCategory.WEARABLES, io.github.tonyispht.devicealert.core.DeviceCategory.of("Fitness tracker / watch"))
        assertEquals(io.github.tonyispht.devicealert.core.DeviceCategory.SECURITY, io.github.tonyispht.devicealert.core.DeviceCategory.of("Doorbell / camera"))
        assertEquals(io.github.tonyispht.devicealert.core.DeviceCategory.SECURITY, io.github.tonyispht.devicealert.core.DeviceCategory.of("Body camera / TASER"))
        for (t in listOf("Security camera", "Hacking tool", "Tactical gear", "Weapon optic / rangefinder", "Smart weapon", "Radio / public safety gear"))
            assertEquals(io.github.tonyispht.devicealert.core.DeviceCategory.SECURITY, io.github.tonyispht.devicealert.core.DeviceCategory.of(t))
        assertEquals(io.github.tonyispht.devicealert.core.DeviceCategory.CAMERAS, io.github.tonyispht.devicealert.core.DeviceCategory.of("Action camera"))
        assertEquals(io.github.tonyispht.devicealert.core.DeviceCategory.PHONES_COMPUTERS, io.github.tonyispht.devicealert.core.DeviceCategory.of("Phone"))
        assertNull(io.github.tonyispht.devicealert.core.DeviceCategory.of(null))
    }

    @Test fun categoryRuleRoundTripsAndMatches() {
        val rule = io.github.tonyispht.devicealert.core.DeviceRule.parse("CAT:trackers")!!
        assertTrue(rule.byCategory)
        assertEquals("CAT:TRACKERS", rule.encode())
        val entry = io.github.tonyispht.devicealert.core.WatchEntry(
            id = 1, label = "x", matchType = io.github.tonyispht.devicealert.core.MatchType.DEVICE_RULE, matchValue = rule.encode(),
        )
        val obs = io.github.tonyispht.devicealert.core.Observation("AA:BB:CC:DD:EE:FF", null, null, -50, identityType = "Tracker tag")
        assertTrue(io.github.tonyispht.devicealert.core.DeviceMatcher.matches(entry, obs))
        assertTrue(!io.github.tonyispht.devicealert.core.DeviceMatcher.matches(entry, obs.copy(identityType = "Phone")))
    }
}

class LocateToolsTest {
    @Test fun smootherIgnoresASingleSpikeButFollowsARealChange() {
        val s = io.github.tonyispht.devicealert.core.RssiSmoother()
        repeat(5) { s.add(-70) }
        val afterSpike = s.add(-40)
        assertTrue(afterSpike < -65)
        s.add(-40); val moved = s.add(-40)
        assertTrue(moved > -50)
    }

    @Test fun rangeChangesTheNeedle() {
        assertTrue(io.github.tonyispht.devicealert.core.LocateRange.FAR.strength(-80.0) > io.github.tonyispht.devicealert.core.LocateRange.NORMAL.strength(-80.0))
        assertTrue(io.github.tonyispht.devicealert.core.LocateRange.CLOSE.strength(-80.0) < io.github.tonyispht.devicealert.core.LocateRange.NORMAL.strength(-80.0))
    }

    @Test fun followPicksTheSameKindThatAppearedAfterward() {
        val c = io.github.tonyispht.devicealert.core.FollowDevice.Candidate("5A:11:22:33:44:55", -62, 10_000, "AirPods")
        val other = io.github.tonyispht.devicealert.core.FollowDevice.Candidate("5A:11:22:33:44:66", -62, 10_000, "iPhone")
        val old = io.github.tonyispht.devicealert.core.FollowDevice.Candidate("5A:11:22:33:44:77", -62, 500, "AirPods")
        assertEquals(c, io.github.tonyispht.devicealert.core.FollowDevice.pick("AirPods", -60.0, 9_000, listOf(other, old, c)))
        assertNull(io.github.tonyispht.devicealert.core.FollowDevice.pick("AirPods", -60.0, 9_000, listOf(c, c.copy(address = "5A:11:22:33:44:88", rssi = -63))))
        assertNull(io.github.tonyispht.devicealert.core.FollowDevice.pick(null, -60.0, 9_000, listOf(c)))
    }

    @Test fun sectorsFindTheStrongestDirection() {
        val h = io.github.tonyispht.devicealert.core.HeadingSectors()
        h.record(10f, -80.0); h.record(95f, -55.0); h.record(100f, -70.0); h.record(350f, -75.0)
        assertEquals(105f, h.bestHeading()!!, 0.01f)
        assertEquals(-55.0, h.valueAt(3)!!, 0.01)
        assertEquals(11, h.sector(-5f))
    }
}

class AdvDecoderTest {
    private fun dec(m: Map<Int, String> = emptyMap(), s: Map<String, String> = emptyMap()) =
        io.github.tonyispht.devicealert.core.devicedb.AdvDecoder.decode(m, s)
    private fun value(r: List<io.github.tonyispht.devicealert.core.devicedb.Reading>, l: String) = r.firstOrNull { it.label == l }?.value

    @Test fun ruuviFormat5() {
        // Example from the Ruuvi format 5 documentation: 24.3 C, 53.49 %, 1000.44 hPa, 2.977 V.
        val r = dec(m = mapOf(0x0499 to "0512FC5394C37C0004FFFC040CAC364200CDCBB8334C884F"))
        assertEquals("24.3 °C (75.7 °F)", value(r, "Temperature"))
        assertEquals("53.5 %", value(r, "Humidity"))
        assertEquals("1000.4 hPa", value(r, "Pressure"))
        assertEquals("2977 mV", value(r, "Battery voltage"))
    }

    @Test fun goveeH5075AndH5074() {
        val a = dec(m = mapOf(0xEC88 to "000312B364")) // 0x0312B3 = 201395 -> 20.1 C, 39.5 %, battery 100
        assertEquals("20.1 °C (68.2 °F)", value(a, "Temperature"))
        assertEquals("39.5 %", value(a, "Humidity"))
        assertEquals("100 %", value(a, "Battery"))
        val b = dec(m = mapOf(0xEC88 to "00D2086C1A5501")) // 0x08D2 = 2258 -> 22.58 C, 0x1A6C = 6764 -> 67.64 %
        assertEquals("22.6 °C (72.6 °F)", value(b, "Temperature"))
        assertEquals("67.6 %", value(b, "Humidity"))
    }

    @Test fun switchBotAtcAndEddystone() {
        val sb = dec(s = mapOf("fd3d" to "54005F009C3D")) // temp 0x9C&0x7f = 28 + 0.0 ... 
        assertTrue(value(sb, "Temperature")!!.startsWith("28.0"))
        assertEquals("95 %", value(sb, "Battery"))
        assertEquals("61.0 %", value(sb, "Humidity"))
        val atc = dec(s = mapOf("181a" to "A4C138010203" + "00F5" + "32" + "5A" + "0B54" + "07"))
        assertEquals("24.5 °C (76.1 °F)", value(atc, "Temperature"))
        assertEquals("90 %", value(atc, "Battery"))
        val url = dec(s = mapOf("feaa" to "1000036578616d706c6507")) // https://example.com
        assertEquals("https://example.com", value(url, "Eddystone URL"))
    }

    @Test fun iBeaconAndAirPodsBattery() {
        val ib = dec(m = mapOf(0x004C to "0215" + "00112233445566778899aabbccddeeff" + "0001" + "0002" + "c5"))
        assertEquals("1 / 2", value(ib, "Major / minor"))
        assertEquals("-59 dBm at 3.3 ft", value(ib, "Calibrated power"))
        val pods = dec(m = mapOf(0x004C to "071901" + "0220" + "75" + "9a" + "09" + "0000"))
        assertEquals("90 %", value(pods, "Pod A"))
        assertEquals("100 %", value(pods, "Pod B"))
        assertEquals("90 %", value(pods, "Case"))
    }

    @Test fun summaryAndGattValues() {
        val r = dec(m = mapOf(0xEC88 to "000312B364"))
        assertEquals("20.1 °C (68.2 °F) · 39.5 % · 🔋100 %", io.github.tonyispht.devicealert.core.devicedb.AdvDecoder.summary(r))
        val g = io.github.tonyispht.devicealert.core.devicedb.GattValues
        assertEquals("87 %", g.describe("2a19", byteArrayOf(87)))
        assertEquals("21.50 °C", g.describe("2a6e", byteArrayOf(0x66, 0x08)))
        assertEquals("Acme", g.describe("2a29", "Acme".toByteArray()))
    }
}

class CategoryWatchTest {
    @Test fun chosenCategoriesBecomeRulesThatMatchOnlyThoseTypes() {
        val entries = io.github.tonyispht.devicealert.core.CategoryWatch.entries(setOf("SECURITY", "WEARABLES", "BOGUS"))
        assertEquals(2, entries.size)
        assertTrue(entries.all { it.id <= io.github.tonyispht.devicealert.core.CategoryWatch.FIRST_ID })
        val obs = io.github.tonyispht.devicealert.core.Observation("AA:BB:CC:DD:EE:FF", null, null, -60, identityType = "Security camera")
        val hit = io.github.tonyispht.devicealert.core.DeviceMatcher.matchingEntries(entries, obs)
        assertEquals(1, hit.size)
        assertEquals("Any security and tactical", hit[0].label)
        assertEquals(0, io.github.tonyispht.devicealert.core.DeviceMatcher.matchingEntries(entries, obs.copy(identityType = "Phone")).size)
        assertTrue(io.github.tonyispht.devicealert.core.CategoryWatch.entries(emptySet()).isEmpty())
    }
}

class ToneWavTest {
    @Test fun everyGeneratedSoundIsAValidShortWav() {
        for (k in io.github.tonyispht.devicealert.core.NewDeviceSoundKind.entries) {
            if (k == io.github.tonyispht.devicealert.core.NewDeviceSoundKind.WHOOSH) continue
            val b = io.github.tonyispht.devicealert.core.ToneWav.bytes(k)
            assertEquals("RIFF", String(b, 0, 4))
            assertEquals("WAVE", String(b, 8, 4))
            assertTrue("${k.name} length", b.size in 3_000..40_000)
            assertTrue(b.drop(44).any { it.toInt() != 0 })
        }
        assertEquals(io.github.tonyispht.devicealert.core.NewDeviceSoundKind.HEARTBEAT, io.github.tonyispht.devicealert.core.NewDeviceSoundKind.parse("nonsense"))
    }
}

class NameResolutionTest {
    private fun c(a: String, rssi: Int = -60, named: Boolean = false, skip: Boolean = false, conn: Boolean = true, ago: Long = 1000) =
        io.github.tonyispht.devicealert.core.NameResolution.Candidate(a, rssi, ago, conn, named, skip)

    @Test fun picksTheStrongestUnnamedConnectableDevice() {
        val r = io.github.tonyispht.devicealert.core.NameResolution
        val pick = r.pickNext(listOf(c("A", -70), c("B", -50), c("C", -40, named = true), c("D", -45, skip = true), c("E", -42, conn = false), c("F", -41, ago = 60_000)), emptyMap(), 0L)
        assertEquals("B", pick)
        assertNull(r.pickNext(listOf(c("A", -95)), emptyMap(), 0L))
    }

    @Test fun failedDevicesAreRetriedRarelyAndNotForever() {
        val r = io.github.tonyispht.devicealert.core.NameResolution
        val attempts = mapOf("A" to io.github.tonyispht.devicealert.core.NameResolution.Attempt(1, 0L))
        assertNull(r.pickNext(listOf(c("A")), attempts, 60_000L))
        assertEquals("A", r.pickNext(listOf(c("A")), attempts, 700_000L))
        assertNull(r.pickNext(listOf(c("A")), mapOf("A" to io.github.tonyispht.devicealert.core.NameResolution.Attempt(2, 0L)), 9_999_999L))
        assertEquals("Thermo 1", r.clean("  Thermo 1\u0000 "))
        assertNull(r.clean("   "))
    }
}
