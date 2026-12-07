package io.github.tonyispht.devicealert.core.cluster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClusterEngineTest {
    private var n = 0
    private fun ble(name: String? = null, rssi: Int = -60, vendor: String? = null, type: String? = null, company: Int? = null, service: String? = null) =
        ClusterSignal(
            key = "AA:BB:CC:00:00:%02X".format(n++), radio = Radio.BLUETOOTH, name = name, rssi = rssi, vendor = vendor, type = type,
            companyIds = setOfNotNull(company), serviceUuids = setOfNotNull(service),
        )

    private fun wifi(ssid: String, rssi: Int = -60, vendor: String? = null) =
        ClusterSignal(key = "wifi:$ssid", radio = Radio.WIFI, name = ssid, rssi = rssi, vendor = vendor)

    private fun hits(vararg signals: ClusterSignal): Map<String, ClusterConfidence> {
        val engine = ClusterEngine()
        signals.forEach { engine.observe(it, 1_000) }
        return engine.evaluate(2_000).associate { it.def.id to it.confidence }
    }

    private val square get() = ble(company = 0x0AEB)
    private val zebra get() = ble(company = 0x01F1)
    private val flipper get() = ble(name = "Flipper Zorro", service = "3082")
    private val esp32 get() = ble(vendor = "Espressif Inc.")

    @Test fun paymentReaderAndPrinterIsARetailStore() = assertTrue("retail" in hits(square, wifi("DIRECT-a1-EPSON TM-m30")))

    @Test fun paymentReaderAloneIsNothing() = assertEquals(emptyMap<String, ClusterConfidence>(), hits(square))

    @Test fun printerAloneIsNothing() = assertEquals(emptyMap<String, ClusterConfidence>(), hits(wifi("DIRECT-a6-HP OfficeJet")))

    @Test fun restaurantNeedsPaymentAndSomethingFromAKitchen() {
        assertTrue("restaurant" in hits(square, ble(name = "ThermoWorks Node")))
        assertTrue("restaurant" !in hits(ble(name = "MEATER"), ble(vendor = "Sonos, Inc.")))
    }

    @Test fun officeNeedsPrinterAndSeveralComputers() {
        val pcs = Array(4) { ble(type = "Windows PC") }
        assertTrue("office" in hits(wifi("DIRECT-a6-HP LaserJet"), *pcs))
        assertTrue("office" !in hits(wifi("DIRECT-a6-HP LaserJet"), pcs[0]))
    }

    @Test fun warehouseGymClinicHotelSchoolAndGarage() {
        assertTrue("warehouse" in hits(zebra, ble(name = "Socket S700")))
        assertTrue("gym" in hits(ble(service = "1826"), ble(service = "180d"), ble(service = "180d")))
        assertTrue("clinic" in hits(ble(vendor = "Welch Allyn, Inc."), wifi("Smile Dental Staff")))
        val locks = Array(4) { ble(type = "Smart lock") }
        assertTrue("hotel" in hits(wifi("Marriott_GUEST"), *locks))
        assertTrue("school" in hits(wifi("DIRECT-xx-SMART Board"), wifi("Lincoln Elementary")))
        assertTrue("autoshop" in hits(ble(name = "OBDLink MX+"), ble(name = "Autel MaxiVCI")))
    }

    @Test fun homeHealthGadgetsAreNotAClinic() = assertTrue("clinic" !in hits(ble(service = "1810"), ble(service = "1808")))

    @Test fun flipperWithEsp32IsAHackingKit() = assertTrue("hacking" in hits(flipper, esp32))

    @Test fun esp32sAloneAreNotAHackingKit() = assertTrue("hacking" !in hits(esp32, esp32, esp32))

    @Test fun twoHackingToolsAreLikely() = assertEquals(ClusterConfidence.LIKELY, hits(flipper, wifi("Pineapple_52F1"))["hacking"])

    @Test fun axonGearIsPoliceNearby() {
        assertEquals(ClusterConfidence.POSSIBLE, hits(ble(vendor = "Axon Enterprise, Inc."))["police"])
        assertEquals(ClusterConfidence.LIKELY, hits(ble(vendor = "Axon Enterprise, Inc."), ble(name = "Signal Sidearm"))["police"])
    }

    @Test fun flockNamesAreSurveillanceButFlockhartIsNot() {
        assertTrue("surveillance" in hits(wifi("Flock-A1B2C3")))
        assertTrue("surveillance" in hits(ble(name = "FS Ext Battery")))
        assertTrue("surveillance" !in hits(wifi("Flockhart Family WiFi")))
    }

    @Test fun cameraSetupHotspotMustBeCloseAndIsOnlyEverPossible() {
        assertEquals(ClusterConfidence.POSSIBLE, hits(wifi("IPCAM-83F2", rssi = -50))["hidden_camera"])
        assertTrue("hidden_camera" !in hits(wifi("IPCAM-83F2", rssi = -80)))
    }

    @Test fun bareSerialModuleMustBeCloseAndIsOnlyEverPossible() {
        assertEquals(ClusterConfidence.POSSIBLE, hits(ble(name = "HC-05", rssi = -55))["skimmer"])
        assertTrue("skimmer" !in hits(ble(name = "HC-05", rssi = -80)))
    }

    @Test fun droneShootMusicGamingFitnessCampMarinaAndRadio() {
        assertTrue("drone" in hits(ble(service = "fffa")))
        assertTrue("shoot" in hits(ble(name = "GoPro 1234"), ble(name = "DJI Mic 2")))
        assertTrue("music" in hits(ble(service = "03b80e5a-ede8-4b33-a751-6ce34ec4c700"), ble(name = "BOSS Katana")))
        assertTrue("gaming" in hits(ble(name = "Steam Deck"), ble(type = "Game console / controller"), ble(name = "Xbox Wireless Controller")))
        assertTrue("riders" in hits(ble(service = "1818"), ble(service = "180d")))
        assertTrue("camp" in hits(ble(name = "EcoFlow DELTA"), ble(company = 0x02E1)))
        assertTrue("marina" in hits(ble(name = "Raymarine Dragonfly"), ble(company = 0x02E1)))
        assertTrue("radio" in hits(ble(name = "Meshtastic_a1f2"), ble(name = "GPSMAP 66i")))
    }

    @Test fun farAwayDevicesDoNotCount() = assertEquals(emptyMap<String, ClusterConfidence>(), hits(square, ble(company = 0x01F1, rssi = -95)))

    @Test fun devicesNotHeardForAWhileDropOutOfTheGroup() {
        val engine = ClusterEngine()
        engine.observe(square, 0)
        engine.observe(wifi("DIRECT-a1-EPSON TM-m30"), 200_000)
        assertTrue(engine.evaluate(200_000).none { it.def.id == "retail" })
    }

    @Test fun evidenceNamesWhatWasSeen() {
        val engine = ClusterEngine()
        engine.observe(flipper, 0)
        engine.observe(esp32, 0)
        val hit = engine.evaluate(0).single { it.def.id == "hacking" }
        assertEquals(listOf("Flipper Zero", "ESP32 or other DIY board"), hit.evidence.map { it.clue })
        assertEquals("Flipper Zorro", hit.evidence[0].device)
    }

    @Test fun aClusterAlertsOnceThenAgainOnlyAfterItHasBeenGone() {
        val engine = ClusterEngine()
        fun see(at: Long): List<String> {
            engine.observe(ble(vendor = "Axon Enterprise, Inc.").copy(key = "x"), at)
            return engine.newAlerts(engine.evaluate(at), at).map { it.def.id }
        }
        assertEquals(listOf("police"), see(0))
        assertEquals(emptyList<String>(), see(30_000))
        assertEquals(listOf("police"), see(30_000 + ClusterEngine.REARM_MILLIS + 1))
    }

    @Test fun aDeviceMarkedNotThisOneStopsCounting() {
        val engine = ClusterEngine()
        engine.observe(flipper, 0)
        engine.observe(esp32, 0)
        val flipperKeys = engine.evaluate(0).single { it.def.id == "hacking" }.evidence[0].keys
        engine.ignored = flipperKeys.toSet()
        assertTrue(engine.evaluate(0).isEmpty())
    }

    @Test fun anOlderReportDoesNotAgeADeviceThatWasJustHeard() {
        val engine = ClusterEngine()
        val axon = ble(vendor = "Axon Enterprise, Inc.")
        engine.observe(axon, 100_000)
        engine.observe(axon, 1_000) // the Home list repeats an older reading
        assertEquals(1, engine.evaluate(150_000).size)
    }

    @Test fun everydayNamesAreNotMistakenForGear() {
        assertTrue("retail" !in hits(ble(name = "Clover's iPhone"), wifi("DIRECT-a1-EPSON TM-m30")))
        assertTrue("office" !in hits(wifi("Brotherhood"), ble(type = "Computer"), ble(type = "Computer"), ble(type = "Computer")))
        assertTrue("shoot" !in hits(ble(name = "Rodeo Speaker"), ble(name = "GoPro 1234")))
    }

    @Test fun everyClusterHasAUniqueIdAndSaysWhatItLooksFor() {
        val all = ClusterCatalog.all
        assertEquals(22, all.size)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertTrue(all.all { it.title.isNotBlank() && it.looksFor.isNotBlank() })
    }
}
