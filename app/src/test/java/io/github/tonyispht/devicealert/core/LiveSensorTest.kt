package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSensorTest {
    private fun live(key: String, heardAt: Long) = SensorHistory.anyLive(mapOf(key to (1.0 to heardAt)), 100_000)

    @Test fun aRecentTemperatureHumidityOrPressureCounts() {
        assertTrue(live("A|TEMP", 90_000))
        assertTrue(live("A|HUMIDITY", 90_000))
        assertTrue(live("A|PRESSURE", 90_000))
    }

    @Test fun aBatteryLevelAloneIsNotASensor() = assertFalse(live("A|BATTERY", 90_000))

    @Test fun anOldReadingDoesNotCount() = assertFalse(live("A|TEMP", 30_000))

    @Test fun nothingHeardIsNotLive() = assertFalse(SensorHistory.anyLive(emptyMap(), 100_000))
}
