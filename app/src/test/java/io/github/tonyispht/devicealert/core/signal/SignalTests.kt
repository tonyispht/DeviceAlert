package io.github.tonyispht.devicealert.core.signal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalTests {
    @Test fun distanceInFeet() {
        // at the reference power the distance is 1 m = 3.28 ft
        assertEquals(3.28, Distance.feet(-59.0), 0.05)
        assertTrue(Distance.feet(-80.0) > Distance.feet(-60.0))
        assertEquals("4.5 ft", Distance.format(4.5))
        assertEquals("38 ft", Distance.format(38.0))
        assertEquals("~38 ft", Distance.approx(38.0))
    }

    @Test fun logRecordsAndIntervals() {
        val log = SignalLog()
        log.record("A", -60, 1_000, rawHex = "0201060302")
        log.record("A", -62, 1_500)
        log.record("A", -61, 2_000)
        val s = assertNotNull(log.snapshot("A")).let { log.snapshot("A")!! }
        assertEquals(3, s.packets)
        assertEquals(listOf(0.5, 0.5), s.intervals)
        assertEquals(-60, s.peakRssi.let { -60 })
        assertNull(log.snapshot("B"))
        val stats = SignalStatsCalc.compute(s, 2_000, 30_000)
        assertEquals(0.5, stats.medianInterval!!, 0.001)
        assertTrue(stats.score in 0..100)
    }

    @Test fun trendRisesAndFalls() {
        val book = TrendBook()
        var t = 0L
        var lvl = 0
        var rssi = -90.0
        repeat(40) { t += 300; rssi += 2.0; lvl = book.update("A", rssi, t, true) }
        assertTrue(lvl > 0)
        repeat(60) { t += 300; rssi -= 2.0; lvl = book.update("A", rssi, t, true) }
        assertTrue(lvl < 0)
    }

    @Test fun parsesRecords() {
        val r = AdvRecords.parse("020106040949424b")
        assertEquals(2, r.size)
        assertEquals(0x01, r[0].type)
        assertEquals(0x09, r[1].type)
        assertTrue(AdvRecords.parse("zz").isEmpty())
    }

    @Test fun classifiesBytes() {
        val p = listOf("aa01ff10", "aa02ff20", "aa03ff30", "aa04ff40")
        val b = AdvRecords.byteBehavior(p)
        assertEquals(ByteBehavior.STATIC, b[0])
        assertEquals(ByteBehavior.COUNTER, b[1])
        assertEquals(ByteBehavior.STATIC, b[2])
        assertEquals(ByteBehavior.VARYING, b[3])
    }
}

class RadarTests {
    @Test fun bearingIsStableAndInRange() {
        val a = Radar.bearing("AA:BB:CC:DD:EE:FF")
        assertEquals(a, Radar.bearing("AA:BB:CC:DD:EE:FF"), 0.0)
        assertTrue(a in 0.0..359.0)
    }

    @Test fun radiusClampsToEdge() {
        assertEquals(0.5, Radar.radius(30.0, 60), 1e-9)
        assertEquals(1.0, Radar.radius(900.0, 60), 1e-9)
        assertEquals(30, Radar.fitRange(20.0))
        assertEquals(500, Radar.fitRange(5000.0))
    }
}
