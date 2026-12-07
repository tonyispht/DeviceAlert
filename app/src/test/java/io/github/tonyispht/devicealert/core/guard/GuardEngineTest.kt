package io.github.tonyispht.devicealert.core.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardEngineTest {
    private fun dev(k: String, rssi: Int = -60, tracker: Boolean = false) = GuardDevice(k, k, rssi, tracker)

    @Test fun learnsThenAlertsOnNewcomer() {
        val g = GuardEngine(GuardConfig(learnSeconds = 60))
        g.start(0)
        assertEquals(GuardPhase.LEARNING, g.phase(0))
        g.sample(30_000, listOf(dev("tv")), setOf("ap1"))
        g.sample(60_000, listOf(dev("tv")), setOf("ap1"))
        assertEquals(GuardPhase.GUARDING, g.phase(60_000))
        assertTrue("tv" in g.baseline)
        var alerts = emptyList<GuardAlert>()
        for (i in 1..6) alerts = alerts + g.sample(60_000L + i * 30_000L, listOf(dev("tv"), dev("stranger")), setOf("ap1"))
        assertEquals(1, alerts.count { it.kind == GuardKind.NEWCOMER && it.key == "stranger" })
        assertTrue(alerts.none { it.key == "tv" })
    }

    @Test fun farDevicesAreIgnored() {
        val g = GuardEngine(GuardConfig(learnSeconds = 30), baseline = setOf("tv"))
        g.start(0)
        val a = (1..10).flatMap { g.sample(it * 30_000L, listOf(dev("far", -95)), setOf("ap1")) }
        assertTrue(a.isEmpty())
    }

    @Test fun trackerAlertsOnce() {
        val g = GuardEngine(GuardConfig(learnSeconds = 30), baseline = setOf("tv"))
        g.start(0)
        val a = (1..10).flatMap { g.sample(it * 30_000L, listOf(dev("tag", -60, tracker = true)), setOf("ap1")) }
        assertEquals(1, a.count { it.kind == GuardKind.TRACKER })
    }

    @Test fun followsAcrossPlaces() {
        val g = GuardEngine(GuardConfig(learnSeconds = 30, baselineAlert = false, followPlaces = 3, followMinutes = 5), baseline = setOf("x"))
        g.start(0)
        val aps = listOf(setOf("a1", "a2"), setOf("b1", "b2"), setOf("c1", "c2"))
        var t = 0L
        val alerts = ArrayList<GuardAlert>()
        for (ap in aps) repeat(4) { t += 30_000; alerts += g.sample(t, listOf(dev("tail")), ap) }
        repeat(2) { t += 30_000; alerts += g.sample(t, listOf(dev("tail")), aps[2]) }
        assertEquals(1, alerts.count { it.kind == GuardKind.FOLLOWING })
        assertEquals(3, g.placeCount)
    }

    private fun travel(g: GuardEngine, devices: List<GuardDevice>): List<GuardAlert> {
        g.start(0)
        var t = 0L
        val alerts = ArrayList<GuardAlert>()
        for (ap in listOf(setOf("a1", "a2"), setOf("b1", "b2"), setOf("c1", "c2"))) repeat(5) { t += 30_000; alerts += g.sample(t, devices, ap) }
        return alerts
    }

    private val travelConfig = GuardConfig(learnSeconds = 30, baselineAlert = false, followPlaces = 3, followMinutes = 5)

    @Test fun twoStrangersMovingTogetherAreReportedOnceAsAGroup() {
        val alerts = travel(GuardEngine(travelConfig, baseline = setOf("x")), listOf(dev("a"), dev("b")))
        assertEquals(1, alerts.count { it.kind == GuardKind.GROUP })
    }

    @Test fun myUsualDevicesAreNotAGroupFollowingMe() {
        val alerts = travel(GuardEngine(travelConfig, baseline = setOf("watch", "buds")), listOf(dev("watch"), dev("buds"), dev("a")))
        assertTrue(alerts.none { it.kind == GuardKind.GROUP })
    }

    @Test fun similarityIsJaccard() {
        assertEquals(1.0 / 3.0, GuardEngine.similarity(setOf("a", "b"), setOf("b", "c")), 1e-9)
        assertEquals(0.0, GuardEngine.similarity(emptySet(), setOf("a")), 0.0)
    }
}
