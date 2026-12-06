package io.github.tonyispht.devicealert.core.signal

import java.util.Locale
import kotlin.math.pow

/**
 * Rough distance from signal strength, in feet.
 *
 * Log-distance path loss with an indoor-ish exponent (2.0 is free space, 3 and more is a cluttered room). When the
 * device advertises its transmit power the 1 m reference is that power minus 41 dB (free-space loss at 2.4 GHz); otherwise
 * -59 dBm at 1 m is assumed. Walls, bodies and antennas change the real value a lot, so everything shown is a guess and
 * the screens always show it with a range.
 */
object Distance {
    const val PATH_LOSS_N = 2.2
    const val FEET_PER_METER = 3.28084
    const val FEET_PER_MILE = 5280.0
    const val MIN_FEET = 0.3
    const val MAX_FEET = 1640.0

    /** Radar range steps in feet, the old 5 / 10 / 20 / 40 / 80 / 160 metres rounded to easy numbers. */
    val RADAR_RANGES_FEET: List<Int> = listOf(15, 30, 60, 120, 250, 500)

    fun feet(rssi: Double, txPower: Int? = null, n: Double = PATH_LOSS_N): Double {
        val reference = if (txPower != null && txPower in -30..20) txPower - 41 else -59
        val meters = 10.0.pow((reference - rssi) / (10.0 * n))
        return (meters * FEET_PER_METER).coerceIn(MIN_FEET, MAX_FEET)
    }

    /** Plausible (near, far) around [feet]: indoor shadowing is roughly plus or minus 6 dB, a factor of about 1.9. */
    fun band(feet: Double, sigmaDb: Double = 6.0, n: Double = PATH_LOSS_N): Pair<Double, Double> {
        val k = 10.0.pow(sigmaDb / (10.0 * n))
        return feet / k to feet * k
    }

    /** "4.5 ft", "38 ft", "0.2 mi". */
    fun format(feet: Double): String = when {
        feet < 10.0 -> String.format(Locale.US, "%.1f ft", feet)
        feet < 1000.0 -> String.format(Locale.US, "%.0f ft", feet)
        else -> String.format(Locale.US, "%.1f mi", feet / FEET_PER_MILE)
    }

    /** Short form for list rows: "~12 ft". */
    fun approx(feet: Double): String = "~" + format(feet)

    /** "6 to 22 ft": the estimate with its plausible range. */
    fun formatBand(feet: Double): String {
        val (near, far) = band(feet)
        return if (far < 1000.0) "${number(near)} to ${format(far)}" else "${format(near)} to ${format(far)}"
    }

    private fun number(feet: Double): String =
        if (feet < 10.0) String.format(Locale.US, "%.1f", feet) else String.format(Locale.US, "%.0f", feet)

    fun metersToFeet(meters: Double): Double = meters * FEET_PER_METER

    fun metersPerSecondToMph(mps: Double): Double = mps * 2.236936
}
