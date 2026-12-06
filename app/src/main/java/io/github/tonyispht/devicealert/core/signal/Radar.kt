package io.github.tonyispht.devicealert.core.signal

import java.util.zip.CRC32
import kotlin.math.cos
import kotlin.math.sin

/**
 * Math for the radar view. A Bluetooth signal has no direction, so each device gets a fixed made-up bearing from its
 * address; only the distance from the middle means anything. Say so on screen.
 */
object Radar {
    /** Bearing in degrees (0 = up, clockwise) that stays the same for the same [identity]. */
    fun bearing(identity: String): Double {
        val crc = CRC32().apply { update(identity.toByteArray()) }
        return (crc.value % 360L).toDouble()
    }

    /** Distance from the middle as a share of the radius, 0..1. A device farther than [rangeFeet] sits on the edge. */
    fun radius(feet: Double, rangeFeet: Int): Double = (feet / rangeFeet).coerceIn(0.0, 1.0)

    /** Position relative to the middle for a unit radius: x right, y down. */
    fun position(identity: String, feet: Double, rangeFeet: Int): Pair<Double, Double> {
        val a = Math.toRadians(bearing(identity))
        val r = radius(feet, rangeFeet)
        return r * sin(a) to -r * cos(a)
    }

    /** The smallest listed range that still fits [feet], or the largest. */
    fun fitRange(feet: Double): Int = Distance.RADAR_RANGES_FEET.firstOrNull { feet <= it } ?: Distance.RADAR_RANGES_FEET.last()
}
