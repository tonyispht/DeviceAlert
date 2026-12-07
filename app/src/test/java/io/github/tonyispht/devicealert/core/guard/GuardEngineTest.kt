package io.github.tonyispht.devicealert.core.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardEngineTest {
    private fun dev(k: String, rssi: Int = -60, tracker: Boolean = false, mine: Boolean = false, hidden: Boolean = false) =
        GuardDevice(k, k, rssi, tracker, mine = mine, hidden = hidden)

    private val home = SavedPlace(1, "Home", wifi = setOf("h1", "h2"), usual = setOf("tv"))
    private val work = SavedPlace(2, "Work", wifi = setOf("w1", "w2"), usual = setOf("printer"))

    /** [count] samples 30 s apart, starting after [from]. */
    private fun GuardEngine.run(from: Long, count: Int, devices: List<GuardDevice>, wifi: Set<String>) =
        (1..count).flatMap { sample(from + it * 30_000L, devices, wifi) }

    @Test fun learnsTheFirstPlaceThenAlertsOnNewcomerThere() {
        val g = GuardEngine(GuardConfig(learnSeconds = 60))
        g.start(0)
        assertEquals(GuardPhase.LEARNING, g.phase())
        g.run(0, 3, listOf(dev("tv")), setOf("ap1"))
        assertEquals(GuardPhase.GUARDING, g.phase())
        assertTrue("tv" in g.book.saved.single().usual)
        val alerts = g.run(90_000, 6, listOf(dev("tv"), dev("stranger")), setOf("ap1"))
        assertEquals(1, alerts.count { it.kind == GuardKind.NEWCOMER && it.key == "stranger" })
        assertTrue(alerts.none { it.key == "tv" })
    }

    @Test fun learningTimeStartsWithTheFirstThingHeard() {
        val g = GuardEngine(GuardConfig(learnSeconds = 60))
        g.start(0)
        g.sample(3_600_000, listOf(dev("tv")), setOf("ap1"))
        assertEquals(GuardPhase.LEARNING, g.phase())
    }

    @Test fun eachTaughtPlaceHasItsOwnNormal() {
        val g = GuardEngine(places = listOf(home, work))
        g.start(0)
        val alerts = g.run(0, 8, listOf(dev("printer")), setOf("w1", "w2"))
        assertTrue(alerts.isEmpty())
        assertEquals("Work", g.book.current?.name)
    }

    @Test fun noNewcomerAlertsSomewhereNotTaught() {
        val g = GuardEngine(places = listOf(home))
        g.start(0)
        assertTrue(g.run(0, 10, listOf(dev("stranger")), setOf("cafe")).isEmpty())
    }

    @Test fun myOwnAndHiddenDevicesNeverAlert() {
        val g = GuardEngine(places = listOf(home))
        g.start(0)
        val devices = listOf(dev("watch", mine = true), dev("bulb", hidden = true), dev("tag", tracker = true, mine = true))
        assertTrue(g.run(0, 80, devices, setOf("h1")).isEmpty())
    }

    @Test fun farDevicesAreIgnored() {
        val g = GuardEngine(places = listOf(home))
        g.start(0)
        assertTrue(g.run(0, 10, listOf(dev("far", -95)), setOf("h1")).isEmpty())
    }

    @Test fun aTagThatStaysAtATaughtPlaceIsNotReported() {
        val g = GuardEngine(places = listOf(home))
        g.start(0)
        assertTrue(g.run(0, 80, listOf(dev("tag", tracker = true)), setOf("h1", "h2")).isEmpty())
    }

    @Test fun aTagThatMovesWithYouIsReportedOnce() {
        val g = GuardEngine(places = listOf(home, work))
        g.start(0)
        val tag = listOf(dev("tag", tracker = true))
        val first = g.run(0, 15, tag, setOf("h1", "h2"))
        assertTrue(first.isEmpty())
        val after = g.run(15 * 30_000L, 15, tag, setOf("w1", "w2"))
        assertEquals(1, after.count { it.kind == GuardKind.TRACKER })
    }

    @Test fun aTagSomewhereNotTaughtIsReportedAfterHalfAnHour() {
        val g = GuardEngine(places = listOf(home))
        g.start(0)
        val tag = listOf(dev("tag", tracker = true))
        assertTrue(g.run(0, 59, tag, setOf("elsewhere")).isEmpty())
        assertEquals(1, g.run(59 * 30_000L, 5, tag, setOf("elsewhere")).count { it.kind == GuardKind.TRACKER })
    }

    private fun travel(g: GuardEngine, devices: List<GuardDevice>): List<GuardAlert> {
        g.start(0)
        var t = 0L
        val alerts = ArrayList<GuardAlert>()
        for (ap in listOf(setOf("a1", "a2"), setOf("b1", "b2"), setOf("c1", "c2"))) repeat(5) { t += 30_000; alerts += g.sample(t, devices, ap) }
        return alerts
    }

    private val travelConfig = GuardConfig(followPlaces = 3, followMinutes = 5)

    private fun usual(vararg keys: String) = listOf(SavedPlace(1, "Home", wifi = setOf("h1"), usual = keys.toSet()))

    @Test fun followsAcrossPlaces() {
        val alerts = travel(GuardEngine(travelConfig, usual("x")), listOf(dev("tail")))
        assertEquals(1, alerts.count { it.kind == GuardKind.FOLLOWING })
    }

    @Test fun twoStrangersMovingTogetherAreReportedOnceAsAGroup() {
        val alerts = travel(GuardEngine(travelConfig, usual("x")), listOf(dev("a"), dev("b")))
        assertEquals(1, alerts.count { it.kind == GuardKind.GROUP })
        assertEquals(listOf("a", "b"), alerts.single { it.kind == GuardKind.GROUP }.addresses)
    }

    @Test fun myUsualDevicesAreNotFollowingMe() {
        val alerts = travel(GuardEngine(travelConfig, usual("watch", "buds")), listOf(dev("watch"), dev("buds"), dev("a")))
        assertTrue(alerts.none { it.kind == GuardKind.GROUP })
        assertTrue(alerts.none { it.key == "watch" || it.key == "buds" })
    }
}
