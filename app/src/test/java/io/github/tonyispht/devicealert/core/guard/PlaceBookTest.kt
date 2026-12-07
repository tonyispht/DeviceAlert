package io.github.tonyispht.devicealert.core.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaceBookTest {
    @Test fun wifiTellsPlacesApartEvenWithTheSameGearAlong() {
        val b = PlaceBook()
        val gear = setOf("watch", "buds")
        val a = b.locate(0, setOf("a1"), gear)
        val c = b.locate(1, setOf("c1"), gear)
        assertNotEquals(a?.id, c?.id)
    }

    @Test fun staleWifiDoesNotCountAsMoving() {
        val b = PlaceBook()
        val a = b.locate(0, setOf("a1"), emptySet())
        assertEquals(a?.id, b.locate(1, emptySet(), setOf("tv", "pc"))?.id)
        // And the devices learned there still identify it.
        assertEquals(a?.id, b.locate(2, emptySet(), setOf("tv", "pc"))?.id)
        assertEquals(1, b.count)
    }

    @Test fun nothingHeardForAWhileMeansUnknown() {
        val b = PlaceBook()
        b.locate(0, setOf("a1"), emptySet())
        assertNull(b.locate(PlaceBook.STALE_MILLIS + 1, emptySet(), emptySet()))
    }

    @Test fun placeLinesSurviveKeysWithCommasAndBars() {
        val p = SavedPlace(3, "Work", setOf("AA:BB"), setOf("CC:DD"), setOf("fp:tag|004c|feed,fe2c"))
        assertEquals(p, PlaceCodec.decode(PlaceCodec.encode(p)))
    }
}
