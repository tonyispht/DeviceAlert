package io.github.tonyispht.devicealert.core

import io.github.tonyispht.devicealert.core.devicedb.AdvDecoder
import io.github.tonyispht.devicealert.core.devicedb.AdvertisementInfo
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentifier
import io.github.tonyispht.devicealert.core.devicedb.Reading
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorHistoryTest {
    @Test fun firstNumberReadsTheLeadingValue() {
        assertEquals(21.4, SensorHistory.firstNumber("21.4 °C (70.5 °F)")!!, 0.0001)
        assertEquals(-5.0, SensorHistory.firstNumber("-5 °C")!!, 0.0001)
        assertEquals(61.0, SensorHistory.firstNumber("61.0 %")!!, 0.0001)
        assertNull(SensorHistory.firstNumber("n/a"))
    }

    @Test fun extractKeepsTheNumericKindsOnly() {
        val r = listOf(
            Reading("Temperature", "21.4 °C (70.5 °F)"), Reading("Humidity", "61.0 %"), Reading("Pressure", "1013.2 hPa"),
            Reading("Battery", "87 %"), Reading("Battery voltage", "3000 mV"), Reading("Temperature", "99 °C"),
        )
        val m = SensorHistory.extract(r)
        assertEquals(setOf(SensorKind.TEMP, SensorKind.HUMIDITY, SensorKind.PRESSURE, SensorKind.BATTERY), m.keys)
        assertEquals(21.4, m.getValue(SensorKind.TEMP), 0.0001)
        assertEquals(87.0, m.getValue(SensorKind.BATTERY), 0.0001)
    }

    @Test fun recordsAtMostOncePerMinute() {
        assertTrue(SensorHistory.shouldRecord(null, 1000))
        assertFalse(SensorHistory.shouldRecord(1000, 1000 + 59_999))
        assertTrue(SensorHistory.shouldRecord(1000, 1000 + 60_000))
        assertTrue(SensorHistory.shouldRecord(5000, 1000)) // clock moved back
    }

    @Test fun thinKeepsEndsAndSize() {
        val pts = (0 until 1000).toList()
        val t = SensorHistory.thin(pts, 100)
        assertEquals(100, t.size)
        assertEquals(0, t.first())
        assertEquals(999, t.last())
        assertEquals(pts.take(5), SensorHistory.thin(pts.take(5), 100))
    }
}

class SensorRulesTest {
    private fun rule(op: SensorOp, threshold: Double, kind: SensorKind = SensorKind.TEMP, enabled: Boolean = true) =
        SensorRule(1, "AA:BB", "Fridge", kind, op, threshold, enabled)

    @Test fun aboveAndBelowUseTheLatestFreshValue() {
        assertTrue(SensorRules.violated(rule(SensorOp.ABOVE, 8.0), 9.0, 10_000))
        assertFalse(SensorRules.violated(rule(SensorOp.ABOVE, 8.0), 8.0, 10_000))
        assertTrue(SensorRules.violated(rule(SensorOp.BELOW, 0.0), -1.0, 10_000))
        assertFalse(SensorRules.violated(rule(SensorOp.BELOW, 0.0), 5.0, 10_000))
    }

    @Test fun anOldValueDoesNotTriggerAboveOrBelow() {
        assertFalse(SensorRules.violated(rule(SensorOp.ABOVE, 8.0), 20.0, 10 * 60_000L))
        assertFalse(SensorRules.violated(rule(SensorOp.ABOVE, 8.0), null, null))
    }

    @Test fun staleFiresWhenNothingWasHeardForTooLong() {
        assertTrue(SensorRules.violated(rule(SensorOp.STALE, 10.0), 20.0, 11 * 60_000L))
        assertFalse(SensorRules.violated(rule(SensorOp.STALE, 10.0), 20.0, 9 * 60_000L))
        assertFalse(SensorRules.violated(rule(SensorOp.STALE, 10.0), null, null))
    }

    @Test fun disabledRulesNeverFire() {
        assertFalse(SensorRules.violated(rule(SensorOp.ABOVE, 8.0, enabled = false), 50.0, 1000))
    }

    @Test fun entryIdsStayNegativeAndDistinct() {
        assertTrue(SensorRules.entryIdFor(1) < CategoryWatch.FIRST_ID - DeviceCategory.entries.size)
        assertTrue(SensorRules.entryIdFor(1) != SensorRules.entryIdFor(2))
        assertFalse(CategoryWatch.isCategoryEntry(WatchEntry(id = 5, label = "x", matchType = MatchType.MAC, matchValue = "AA")) )
    }

    @Test fun describeMentionsTheThresholdAndUnit() {
        assertEquals("temperature goes above 8 °C (now 9.5 °C)", SensorRules.describe(rule(SensorOp.ABOVE, 8.0), 9.5))
        assertEquals("no reading for more than 10 min", SensorRules.describe(rule(SensorOp.STALE, 10.0), null))
    }
}

class TrackMapTest {
    private fun p(lat: Double, lon: Double, rssi: Double) = TrackPoint(lat, lon, rssi)

    @Test fun offsetsAreInMetresEastAndNorth() {
        val o = p(40.0, -75.0, -60.0)
        val (e, n) = TrackMap.offset(o, p(40.001, -75.0, -60.0))
        assertEquals(0.0, e, 0.01)
        assertEquals(111.32, n, 0.1)
        val (e2, _) = TrackMap.offset(o, p(40.0, -74.999, -60.0))
        assertEquals(85.27, e2, 0.5)
    }

    @Test fun shouldAddNeedsAccuracyAndMovement() {
        val a = p(40.0, -75.0, -60.0)
        assertTrue(TrackMap.shouldAdd(null, a, 5f))
        assertFalse(TrackMap.shouldAdd(null, a, 60f))
        assertFalse(TrackMap.shouldAdd(a, p(40.000001, -75.0, -60.0), 5f))
        assertTrue(TrackMap.shouldAdd(a, p(40.0001, -75.0, -60.0), 5f))
    }

    @Test fun strongestSpotLeansTowardTheStrongestPoints() {
        assertNull(TrackMap.strongestSpot(emptyList()))
        val pts = listOf(p(40.0, -75.0, -80.0), p(40.0001, -75.0, -50.0), p(40.0002, -75.0, -52.0), p(40.0003, -75.0, -90.0))
        val best = TrackMap.strongestSpot(pts)!!
        assertEquals(-50.0, best.rssi, 0.0)
        assertTrue(best.lat > 40.00009 && best.lat < 40.00021)
    }

    @Test fun distanceAndBearingPointTheRightWay() {
        val a = p(40.0, -75.0, -60.0)
        val north = TrackMap.distanceAndBearing(a, p(40.001, -75.0, -60.0))
        assertEquals(111.3, north.first, 0.5); assertEquals(0.0, north.second, 0.5)
        val east = TrackMap.distanceAndBearing(a, p(40.0, -74.999, -60.0))
        assertEquals(90.0, east.second, 0.5)
        val west = TrackMap.distanceAndBearing(a, p(40.0, -75.001, -60.0))
        assertEquals(270.0, west.second, 0.5)
        assertEquals("NE", TrackMap.compassName(45.0)); assertEquals("N", TrackMap.compassName(359.0))
    }

    @Test fun layoutStaysInsideTheBoxAndKeepsNorthUp() {
        val pts = listOf(p(40.0, -75.0, -60.0), p(40.0005, -75.0, -60.0), p(40.0005, -74.9995, -60.0))
        val l = TrackMap.layout(pts, 300.0, 100.0, 10.0)
        assertEquals(3, l.size)
        l.forEach { assertTrue(it.first in 10.0..290.0 && it.second in 10.0..90.0) }
        assertTrue(l[1].second < l[0].second) // further north is higher on screen
        assertEquals(1, TrackMap.layout(listOf(pts[0]), 300.0, 100.0, 10.0).size)
        assertTrue(TrackMap.layout(emptyList(), 300.0, 100.0, 10.0).isEmpty())
    }
}

class RemoteIdAndSuggestionTest {
    private fun le32(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    private fun basicId(id: String): ByteArray {
        val m = ByteArray(25)
        m[0] = 0x00; m[1] = 0x12
        id.toByteArray().copyInto(m, 2)
        return m
    }

    private fun location(): ByteArray {
        val m = ByteArray(25)
        m[0] = 0x10; m[1] = 0x20; m[2] = 90.toByte(); m[3] = 40
        le32(374220000).copyInto(m, 5)
        le32(-1220840000).copyInto(m, 9)
        val alt = (100 + 1000) * 2
        m[15] = alt.toByte(); m[16] = (alt shr 8).toByte()
        return m
    }

    @Test fun remoteIdDecodesSingleMessages() {
        val r = AdvDecoder.decode(emptyMap(), mapOf("fffa" to hex(byteArrayOf(0x0D, 1) + basicId("1581F4XYZ123"))))
        assertEquals("1581F4XYZ123 (serial number)", r.first { it.label == "Remote ID (UAS ID)" }.value)
        val l = AdvDecoder.decode(emptyMap(), mapOf("fffa" to hex(byteArrayOf(0x0D, 2) + location())))
        assertEquals("airborne", l.first { it.label == "Remote ID status" }.value)
        assertEquals("37.42200, -122.08400", l.first { it.label == "Drone position" }.value)
        assertEquals("22.4 mph", l.first { it.label == "Drone speed" }.value)
        assertEquals("328.1 ft", l.first { it.label == "Drone altitude" }.value)
    }

    @Test fun remoteIdDecodesAMessagePack() {
        val pack = byteArrayOf(0x0D, 3, 0xF0.toByte(), 25, 2) + basicId("DRONE42") + location()
        val r = AdvDecoder.decode(emptyMap(), mapOf("fffa" to hex(pack)))
        assertTrue(r.any { it.label == "Remote ID (UAS ID)" && it.value.startsWith("DRONE42") })
        assertTrue(r.any { it.label == "Drone position" })
    }

    @Test fun remoteIdIgnoresJunk() {
        assertTrue(AdvDecoder.decode(emptyMap(), mapOf("fffa" to "0102")).isEmpty())
        assertTrue(AdvDecoder.decode(emptyMap(), mapOf("fffa" to "ff0000" + "00".repeat(30))).isEmpty())
    }

    private val dir = File("src/main/assets/devicedb")
    private val identifier by lazy {
        DeviceIdentifier.fromData(
            File(dir, "oui.bin").readBytes(), File(dir, "companies.tsv").readText(),
            File(dir, "services.tsv").readText(), File(dir, "fingerprints.tsv").readText(), File(dir, "meta.txt").readText(),
        )
    }

    @Test fun remoteIdServiceIsASecurityDrone() {
        val id = identifier.identify(AdvertisementInfo("C1:00:00:00:00:01", null, serviceUuids = listOf("fffa")))
        assertEquals("Drone (Remote ID)", id.type)
        assertEquals(DeviceCategory.SECURITY, DeviceCategory.of(id.type))
    }

    @Test fun newWeatherAndSecurityRulesIdentify() {
        assertEquals("Environment sensor", identifier.identify(AdvertisementInfo("C1:00:00:00:00:02", "GVH5075_1234")).type)
        assertEquals("Environment sensor", identifier.identify(AdvertisementInfo("C1:00:00:00:00:03", "ATC_AB12CD")).type)
        assertEquals("Hacking tool", identifier.identify(AdvertisementInfo("C1:00:00:00:00:04", "Hak5 Thing")).type)
        assertEquals(DeviceCategory.SENSORS, DeviceCategory.of("Environment sensor"))
        assertEquals(DeviceCategory.SECURITY, DeviceCategory.of("Smart lock"))
    }

    @Test fun suggestionsListAllMatchesBestFirst() {
        val s = identifier.suggest(AdvertisementInfo("C1:00:00:00:00:05", "Govee_H5075", serviceUuids = listOf("181a")))
        assertTrue(s.isNotEmpty())
        assertTrue(s.zipWithNext().all { (a, b) -> a.score >= b.score })
        assertTrue(s.any { it.title.contains("Govee") })
        assertTrue(s.any { it.reason.contains("181a") })
    }

    @Test fun suggestionsToleratesATypoInTheName() {
        val s = identifier.suggest(AdvertisementInfo("C1:00:00:00:00:06", "Sensorpus 1234"))
        assertNotNull(s.firstOrNull { it.title.contains("SensorPush") })
        assertTrue(s.first { it.title.contains("SensorPush") }.reason.contains("close to"))
    }

    @Test fun nothingKnownGivesNoSuggestions() {
        assertTrue(identifier.suggest(AdvertisementInfo("C1:00:00:00:00:07", null)).isEmpty())
    }

    @Test fun heartbeatIsTheDefaultSound() {
        assertEquals(NewDeviceSoundKind.HEARTBEAT, NewDeviceSoundKind.DEFAULT)
        assertEquals(NewDeviceSoundKind.HEARTBEAT, AppSettings().newDeviceSoundKind.let { NewDeviceSoundKind.parse(it) })
    }
}

class BackupSensorAndNamesTest {
    @Test fun readNamesModelsAndSensorRulesRoundTrip() {
        val rule = SensorRule(5, "AA:BB:CC:DD:EE:01", "Fridge", SensorKind.TEMP, SensorOp.ABOVE, 8.5, true)
        val text = Backup.format(
            emptyList(), DeviceNames(), IgnoredDevices(),
            readNames = mapOf("AA:BB:CC:DD:EE:02" to "Mac\tbook"), readModels = mapOf("AA:BB:CC:DD:EE:02" to "MacBookPro17,1"),
            sensorRules = listOf(rule, rule.copy(op = SensorOp.STALE, threshold = 15.0, enabled = false)),
        )
        val back = Backup.parse(text)!!
        assertEquals(mapOf("AA:BB:CC:DD:EE:02" to "Mac book"), back.readNames)
        assertEquals(mapOf("AA:BB:CC:DD:EE:02" to "MacBookPro17,1"), back.readModels)
        assertEquals(2, back.sensorRules.size)
        assertEquals(8.5, back.sensorRules[0].threshold, 0.0)
        assertEquals(SensorOp.STALE, back.sensorRules[1].op)
        assertFalse(back.sensorRules[1].enabled)
        val plan = Backup.plan(back, emptyList())
        assertEquals(2, plan.sensorRules.size)
        assertEquals(1, plan.readModels.size)
    }

    @Test fun oldBackupsAndJunkLinesStillLoad() {
        val back = Backup.parse(Backup.HEADER + "\nR\tonlyone\nS\ta\tb\tNOPE\tABOVE\t1\t1\nM\t\t\n")!!
        assertTrue(back.readNames.isEmpty() && back.readModels.isEmpty() && back.sensorRules.isEmpty())
    }
}

class NameResolutionModelTest {
    private fun c(a: String, rssi: Int, named: Boolean, hasModel: Boolean) =
        NameResolution.Candidate(a, rssi, 1000, true, named, false, hasModel)

    @Test fun unnamedDevicesComeBeforeNamedDevicesWithoutAModel() {
        val pick = NameResolution.pickNext(listOf(c("named-strong", -40, true, false), c("unnamed-weak", -70, false, false)), emptyMap(), 0L)
        assertEquals("unnamed-weak", pick)
    }

    @Test fun namedDevicesWithAModelAreLeftAlone() {
        assertNull(NameResolution.pickNext(listOf(c("A", -40, true, true)), emptyMap(), 0L))
        assertEquals("A", NameResolution.pickNext(listOf(c("A", -40, true, false)), emptyMap(), 0L))
    }
}

class Release018Test {
    private val dir = File("src/main/assets/devicedb")
    private fun identifier() = DeviceIdentifier.fromData(
        File(dir, "oui.bin").readBytes(), File(dir, "companies.tsv").readText(),
        File(dir, "services.tsv").readText(), File(dir, "fingerprints.tsv").readText(), File(dir, "meta.txt").readText(),
    )
    private fun hex(vararg v: Int) = v.joinToString("") { "%02x".format(it) }

    @Test fun modelNumbersBecomeProductNamesAndTypes() {
        val m = io.github.tonyispht.devicealert.core.devicedb.ModelNames
        assertEquals("MacBook Pro 13-inch (M1, 2020)" to "Computer", m.lookup("MacBookPro17,1"))
        assertEquals("iPhone 13 Pro" to "Phone", m.lookup("iPhone14,2"))
        assertEquals("Tablet", m.lookup("iPad13,1")!!.second)
        assertEquals("Phone", m.lookup("SM-S918B")!!.second)
        assertEquals("Fitness tracker / watch", m.lookup("SM-R870")!!.second)
        assertNull(m.lookup("Pixel Buds Pro"))
        assertNull(m.lookup("Machine 5"))
        assertNull(m.lookup("X"))
    }

    @Test fun aReadModelIdentifiesTheDeviceAndFixesItsCategory() {
        val id = identifier().identify(AdvertisementInfo("C1:00:00:00:00:10", "Mac", mapOf(0x004C to "1005"), model = "MacBookPro17,1"))
        assertEquals("Computer", id.type)
        assertEquals("MacBook Pro 13-inch (M1, 2020)", id.model)
        assertEquals(DeviceCategory.PHONES_COMPUTERS, DeviceCategory.of(id.type))
        assertEquals(io.github.tonyispht.devicealert.core.devicedb.Confidence.KNOWN, id.confidence)
    }

    @Test fun bthomeDecodesCommonObjects() {
        val temp = 2150 // 21.50 C
        val hum = 5500 // 55.00 %
        val data = hex(0x44, 0x01, 87, 0x02, temp and 0xFF, temp shr 8, 0x03, hum and 0xFF, hum shr 8, 0x1A, 1)
        val r = AdvDecoder.decode(emptyMap(), mapOf("fcd2" to data))
        assertEquals("87 %", r.first { it.label == "Battery" }.value)
        assertTrue(r.first { it.label == "Temperature" }.value.startsWith("21.5 °C"))
        assertEquals("55.0 %", r.first { it.label == "Humidity" }.value)
        assertEquals("open", r.first { it.label == "Door" }.value)
    }

    @Test fun bthomeSkipsEncryptedUnknownAndTruncated() {
        assertTrue(AdvDecoder.decode(emptyMap(), mapOf("fcd2" to hex(0x45, 0x01, 50))).isEmpty()) // encrypted flag
        assertTrue(AdvDecoder.decode(emptyMap(), mapOf("fcd2" to hex(0x40, 0xEE, 1, 2))).isEmpty()) // unknown id first
        assertEquals(1, AdvDecoder.decode(emptyMap(), mapOf("fcd2" to hex(0x40, 0x01, 60, 0x02, 0x10))).size) // truncated temperature
    }

    @Test fun matterSetupIsDecoded() {
        val r = AdvDecoder.decode(emptyMap(), mapOf("fff6" to hex(0x00, 0x34, 0x02, 0xF1, 0xFF, 0x00, 0x80, 0x00)))
        assertTrue(r.single().value.contains("discriminator 564") && r.single().value.contains("0xFFF1") && r.single().value.contains("0x8000"))
    }

    @Test fun serviceCombinationsMatchOnlyWhenAllArePresent() {
        val i = identifier()
        assertEquals("Input device", i.identify(AdvertisementInfo("C1:00:00:00:00:11", null, serviceUuids = listOf("1812", "180f"))).type)
        assertNull(i.identify(AdvertisementInfo("C1:00:00:00:00:12", null, serviceUuids = listOf("180d"), manufacturerHex = emptyMap())).let { if (it.model?.contains("battery") == true) it.type else null })
    }

    @Test fun userRulesBeatBuiltInOnesAndRevisionChanges() {
        val i = identifier()
        val ad = AdvertisementInfo("C1:00:00:00:00:13", "GVH5075_AAAA")
        assertEquals("Environment sensor", i.identify(ad).type)
        val before = i.revision.value
        i.setUserRules(listOf(io.github.tonyispht.devicealert.core.UserRule("name", "gvh5075", "Freezer probe", "Mine").toFingerprint()))
        assertEquals("Freezer probe", i.identify(ad).type)
        assertEquals("Mine", i.identify(ad).model)
        assertTrue(i.revision.value > before)
        i.setUserRules(emptyList())
        assertEquals("Environment sensor", i.identify(ad).type)
    }

    @Test fun teachPatternsPickSteadyClues() {
        val ad = AdvertisementInfo("C1:00:00:00:00:14", "WidgetPro_1A2B", mapOf(0x1234 to "aabbccdd"), listOf("1800", "fe11", "fe22"))
        val p = io.github.tonyispht.devicealert.core.UserRules.patternsFor(ad)
        assertEquals("name" to "widgetpro", p.first().let { it.kind to it.pattern })
        assertTrue(p.any { it.kind == "combo" && it.pattern == "fe11+fe22" })
        assertTrue(p.any { it.kind == "service" && it.pattern == "fe11" })
        assertTrue(p.none { it.pattern == "1800" })
        assertTrue(p.any { it.kind == "company_data" && it.pattern == "1234:aabb" })
        assertTrue(io.github.tonyispht.devicealert.core.UserRules.patternsFor(AdvertisementInfo("C1:00:00:00:00:15", null)).isEmpty())
        assertTrue(io.github.tonyispht.devicealert.core.UserRules.patternsFor(AdvertisementInfo("C1:00:00:00:00:16", "A1B2C3D4E5F6")).none { it.kind == "name" })
    }

    @Test fun userRulesRoundTripAndReplaceTheSameClue() {
        val u = io.github.tonyispht.devicealert.core.UserRules
        val a = io.github.tonyispht.devicealert.core.UserRule("name", "abc1", "Lamp", "")
        val b = io.github.tonyispht.devicealert.core.UserRule("name", "abc1", "Heater", "H1")
        val list = u.add(u.add(emptyList(), a), b)
        assertEquals(listOf(b), list)
        assertEquals(list, u.parse(u.serialize(list)))
        assertTrue(u.parse("bogus\tx\ty\tz\nname\t\tType\t").isEmpty())
    }

    @Test fun downloadedRuleFilesAreCheckedBeforeUse() {
        val U = io.github.tonyispht.devicealert.update.RulesUpdater
        val real = File(dir, "fingerprints.tsv").readText()
        val v = U.versionOf(real)!!
        assertEquals(io.github.tonyispht.devicealert.update.RulesUpdater.Validation.Same, U.validate(real, v))
        val newer = real.replace("rules-version: $v", "rules-version: 99999999")
        assertTrue(U.validate(newer, v) is io.github.tonyispht.devicealert.update.RulesUpdater.Validation.Good)
        assertTrue(U.validate("# rules-version: 99999999\nname\tx\tT\tM\tL\n", v) is io.github.tonyispht.devicealert.update.RulesUpdater.Validation.Bad)
        assertTrue(U.validate(real.replace(Regex("# rules-version: \\d+\\n"), ""), v) is io.github.tonyispht.devicealert.update.RulesUpdater.Validation.Bad)
        val mangled = newer.lines().joinToString("\n") { if (it.startsWith("name\t")) "name only" else it }
        assertTrue(U.validate(mangled, v) is io.github.tonyispht.devicealert.update.RulesUpdater.Validation.Bad)
        val weird = newer + "\nweird\tp\tT\tM\tL\n"
        assertTrue(U.validate(weird, v) is io.github.tonyispht.devicealert.update.RulesUpdater.Validation.Bad)
    }

    @Test fun replacingTheBaseRulesChangesWhatIsRecognized() {
        val i = identifier()
        val ad = AdvertisementInfo("C1:00:00:00:00:17", "Hak5 Thing")
        assertEquals("Hacking tool", i.identify(ad).type)
        i.setBaseRules(DeviceIdentifier.parseRules("name\thak5\tGadget\tNew\tH\n"))
        assertEquals("Gadget", i.identify(ad).type)
    }
}
