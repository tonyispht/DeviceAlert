package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class VehicleWifiTest {
    private fun make(ssid: String, vendor: String? = null) = VehicleWifi.classify(ssid, vendor)?.make

    @Test fun offByDefault() = assertFalse(AppSettings().vehicleWifi)

    @Test fun recognizesMakerDefaultNames() {
        assertEquals("Audi", make("Audi_MMI_4821"))
        assertEquals("Volkswagen", make("VW WLAN 4521"))
        assertEquals("Mercedes-Benz", make("MB Hotspot 12345"))
        assertEquals("GM (Chevrolet, GMC, Buick, Cadillac)", make("WiFi Hotspot 0D6F"))
        assertEquals("Tesla", make("Tesla Model Y"))
        assertEquals("Ford", make("FordPass 1234"))
        assertEquals("Porsche", make("PCM_1234"))
        assertEquals("BMW", make("BMW 54321"))
        assertEquals("Stellantis (Jeep, Ram, Dodge, Chrysler)", make("Uconnect 1A2B"))
        assertEquals("Stellantis (Jeep, Ram, Dodge, Chrysler)", make("RAM 1500"))
        assertEquals("Hyundai / Kia", make("Kia_Sorento"))
    }

    @Test fun recognizesAccessories() {
        assertEquals(VehicleKind.DASHCAM, VehicleWifi.classify("VIOFO_A129_5G", null)?.kind)
        assertEquals(VehicleKind.DASHCAM, VehicleWifi.classify("70mai_d06_1234", null)?.kind)
        assertEquals(VehicleKind.PHONE_ADAPTER, VehicleWifi.classify("AutoKit-8f3c", null)?.kind)
        assertEquals(VehicleKind.PHONE_ADAPTER, VehicleWifi.classify("CarPlay-12AB", null)?.kind)
        assertEquals(VehicleKind.PLUG_IN_HOTSPOT, VehicleWifi.classify("HumX-4F2A", null)?.kind)
    }

    @Test fun ordinaryNetworksAreNotVehicles() {
        listOf(
            "NETGEAR42", "xfinitywifi", "Fordham-Guest", "Incarnation Parish", "MyCareer", "Kiahna's iPhone",
            "Audiophile Lounge", "Volvoxlab", "Scarnet", "DIRECT-7B-HP OfficeJet", "SEATTLE_PUBLIC", "",
        ).forEach { assertNull(it, VehicleWifi.classify(it, "TP-LINK TECHNOLOGIES CO.,LTD.")) }
    }

    @Test fun genericWordsAreOnlyPossible() {
        assertEquals(VehicleConfidence.POSSIBLE, VehicleWifi.classify("Dave's Car WiFi", null)?.confidence)
        assertEquals(VehicleConfidence.POSSIBLE, VehicleWifi.classify("Work Truck", null)?.confidence)
    }

    @Test fun vendorAloneCountsAndHiddenNetworksToo() {
        val m = VehicleWifi.classify("", "Tesla,Inc.")
        assertNotNull(m)
        assertEquals("Tesla", m!!.make)
        assertEquals(VehicleConfidence.LIKELY, m.confidence)
        assertEquals(VehicleKind.HEAD_UNIT, VehicleWifi.classify("", "Harman/Becker Automotive Systems GmbH")?.kind)
    }

    @Test fun nameAndVendorTogetherAreStrong() {
        val m = VehicleWifi.classify("Audi_MMI_4821", "Harman/Becker Automotive Systems GmbH")!!
        assertEquals(VehicleConfidence.STRONG, m.confidence)
        assertEquals("Audi", m.make)
        assertEquals(VehicleKind.CAR, m.kind)
    }

    @Test fun bands() {
        assertEquals("2.4 GHz", VehicleWifi.band(2_437))
        assertEquals("5 GHz", VehicleWifi.band(5_180))
        assertEquals("6 GHz", VehicleWifi.band(5_955))
    }

    @Test fun bookKeepsRecentNetworksVehiclesFirst() {
        val clock = FakeClock(1_000)
        val book = WifiNetworkBook(clock, { if (it.startsWith("4C:FC:AA")) "Tesla,Inc." else null }, forgetAfterMillis = 60_000)
        var list = book.update(
            listOf(
                WifiSighting("00:11:22:33:44:55", "HomeNet", -40, 2_437),
                WifiSighting("4c:fc:aa:01:02:03", "", -70, 5_180),
                WifiSighting("not-a-mac", "Tesla", -30, 2_437),
            ),
        )
        assertEquals(2, list.size)
        assertEquals("4C:FC:AA:01:02:03", list[0].bssid)
        assertEquals("Tesla", list[0].match?.make)

        clock.advance(30_000)
        list = book.update(listOf(WifiSighting("4C:FC:AA:01:02:03", "", -50, 5_180)))
        assertEquals(-50, list[0].bestRssi)
        assertEquals(1_000, list[0].firstSeenMillis)
        assertEquals(2, list.size)

        clock.advance(40_000) // HomeNet last heard 70 s ago
        list = book.current()
        assertEquals(listOf("4C:FC:AA:01:02:03"), list.map { it.bssid })
    }

    @Test fun nameLearnedLaterUpdatesMatch() {
        val clock = FakeClock()
        val book = WifiNetworkBook(clock, { null })
        assertNull(book.update(listOf(WifiSighting("00:11:22:33:44:55", "", -60, 2_437)))[0].match)
        assertEquals("Volkswagen", book.update(listOf(WifiSighting("00:11:22:33:44:55", "VW WLAN 1234", -60, 2_437)))[0].match?.make)
    }
}
