package io.github.tonyispht.devicealert.core

import io.github.tonyispht.devicealert.data.SpotEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class MapTest {
    @Test fun worldCoordinatesRoundTrip() {
        assertEquals(40.7128, MapMath.latOf(MapMath.worldY(40.7128)), 1e-9)
        assertEquals(-74.006, MapMath.lonOf(MapMath.worldX(-74.006)), 1e-9)
        assertEquals(0.5, MapMath.worldY(0.0), 1e-9)
    }

    @Test fun scaleBarPicksARoundLength() {
        assertEquals("200 ft", MapMath.scaleBar(420.0).second)
        assertEquals("1 mi", MapMath.scaleBar(9000.0).second)
        assertEquals("10 ft", MapMath.scaleBar(3.0).second)
    }

    @Test fun aSpotKeepsThePositionOfItsStrongestSignal() {
        val first = SpotEntity("A", 1, 1, 10.0, 20.0, -60, "Tag", 100, 100)
        val weaker = first.merge(SpotEntity("A", 1, 1, 11.0, 21.0, -80, null, 200, 200))
        assertEquals(10.0, weaker.lat, 0.0)
        assertEquals("Tag", weaker.name)
        assertEquals(200, weaker.lastMillis)
        val stronger = weaker.merge(SpotEntity("A", 1, 1, 12.0, 22.0, -40, null, 300, 300))
        assertEquals(12.0, stronger.lat, 0.0)
        assertEquals(100, stronger.firstMillis)
    }
}
