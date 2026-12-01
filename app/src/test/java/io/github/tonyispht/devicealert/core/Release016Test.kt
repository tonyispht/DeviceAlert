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
        assertEquals("10.0 m/s", l.first { it.label == "Drone speed" }.value)
        assertEquals("100.0 m", l.first { it.label == "Drone altitude" }.value)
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
