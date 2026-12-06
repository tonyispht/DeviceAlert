package io.github.tonyispht.devicealert.core.signal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FingerprintTest {
    @Test fun rotatingByAddressBits() {
        assertTrue(Fingerprint.looksRotating("4A:11:22:33:44:55")) // 01xxxxxx resolvable private
        assertTrue(Fingerprint.looksRotating("1A:11:22:33:44:55")) // 00xxxxxx
        assertFalse(Fingerprint.looksRotating("C4:11:22:33:44:55")) // static random
        assertFalse(Fingerprint.looksRotating("A4:11:22:33:44:55"))
    }

    @Test fun sameAdvertsSameKey() {
        val a = Fingerprint.of("4A:11:22:33:44:55", "Watch", listOf(0x004c), listOf("fd6f"))
        val b = Fingerprint.of("5B:99:88:77:66:55", "watch", listOf(0x004c), listOf("FD6F"))
        assertNotNull(a)
        assertEquals(a, b)
    }

    @Test fun tooLittleOrStableGivesNothing() {
        assertNull(Fingerprint.of("4A:11:22:33:44:55", null, emptyList(), emptyList()))
        assertNull(Fingerprint.of("C4:11:22:33:44:55", "x", listOf(1), emptyList()))
        assertEquals("C4:11:22:33:44:55", Fingerprint.key("C4:11:22:33:44:55", "x", listOf(1), emptyList()))
    }
}

class SensorDecodersV28Test {
    private fun v(readings: List<io.github.tonyispht.devicealert.core.devicedb.Reading>, label: String) = readings.firstOrNull { it.label == label }?.value

    @Test fun inkbirdHumiditySensor() {
        // temperature 21.50 C = 2150 = 0x0866 in the company id field; humidity 45.00 = 4500 = 0x1194; battery 80 at byte 5
        val r = io.github.tonyispht.devicealert.core.devicedb.AdvDecoder.decode(mapOf(0x0866 to "941100000050"), emptyMap(), "sps")
        assertEquals("21.5 °C (70.7 °F)", v(r, "Temperature"))
        assertEquals("45.0 %", v(r, "Humidity"))
        assertEquals("80 %", v(r, "Battery"))
    }

    @Test fun thermoProReadsTempAndHumidity() {
        // data = 00 EA 00 32: the company id field holds the first two bytes (00 EA -> 0xEA00); temperature 0x00EA = 23.4, humidity 0x32 = 50
        val r = io.github.tonyispht.devicealert.core.devicedb.AdvDecoder.decode(mapOf(0xEA00 to "0032"), emptyMap(), "TP357 (1234)")
        assertEquals("23.4 °C (74.1 °F)", v(r, "Temperature"))
        assertEquals("50.0 %", v(r, "Humidity"))
    }

    @Test fun qingpingTemperatureAndBattery() {
        val header = ByteArray(8)
        val body = byteArrayOf(1, 4, 0xE6.toByte(), 0x00, 0xF4.toByte(), 0x01, 2, 1, 90)
        val hex = (header + body).joinToString("") { "%02x".format(it) }
        val r = io.github.tonyispht.devicealert.core.devicedb.AdvDecoder.decode(emptyMap(), mapOf("fdcd" to hex))
        assertEquals("23.0 °C (73.4 °F)", v(r, "Temperature")) // 0x00E6 = 230 -> 23.0
        assertEquals("50.0 %", v(r, "Humidity")) // 0x01F4 = 500 -> 50.0
        assertEquals("90 %", v(r, "Battery"))
    }

    @Test fun bthomeAirQualityAndWind() {
        // device info 0x40 (v2, unencrypted); co2 0x12 = 800 ppm (0x0320); pm2.5 0x0D = 12; wind 0x44 = 5.00 m/s (500 = 0x01F4)
        val hex = "40" + "122003" + "0d0c00" + "44f401"
        val r = io.github.tonyispht.devicealert.core.devicedb.AdvDecoder.decode(emptyMap(), mapOf("fcd2" to hex))
        assertEquals("800 ppm", v(r, "CO2"))
        assertEquals("12 µg/m³", v(r, "PM2.5"))
        assertEquals("11.2 mph", v(r, "Wind speed"))
    }

    @Test fun gattWeatherValues() {
        val g = io.github.tonyispht.devicealert.core.devicedb.GattValues
        assertEquals("11.2 mph", g.describe("2a70", byteArrayOf(0xF4.toByte(), 0x01)))
        assertEquals("72 bpm", g.describe("2a37", byteArrayOf(0x00, 72)))
        assertEquals("20 °C (68 °F)", g.describe("2a7b", byteArrayOf(20)))
    }
}

class DroneWifiTest {
    @Test fun recognizesDronesAndActionCams() {
        val v = io.github.tonyispht.devicealert.core.VehicleWifi
        assertEquals(io.github.tonyispht.devicealert.core.VehicleKind.DRONE, v.classify("TELLO-ABC123", null)?.kind)
        assertEquals(io.github.tonyispht.devicealert.core.VehicleKind.ACTION_CAM, v.classify("GoPro HERO10", null)?.kind)
    }
}
