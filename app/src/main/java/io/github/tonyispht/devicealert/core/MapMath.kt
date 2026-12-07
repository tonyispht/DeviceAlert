package io.github.tonyispht.devicealert.core

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sinh
import kotlin.math.tan

/** Web map geometry. World coordinates run 0..1 from the west edge and from the north edge, as map tiles do. */
object MapMath {
    private const val MAX_LATITUDE = 85.0511
    private const val EQUATOR_FEET = 131_479_713.0

    /** Size of a "same spot" square in degrees of latitude: about 110 feet. */
    const val CELL_DEGREES = 0.0003

    fun worldX(lon: Double): Double = (lon + 180.0) / 360.0

    fun worldY(lat: Double): Double {
        val r = lat.coerceIn(-MAX_LATITUDE, MAX_LATITUDE) * PI / 180
        return (1 - ln(tan(r) + 1 / cos(r)) / PI) / 2
    }

    fun lonOf(x: Double): Double = x * 360.0 - 180.0

    fun latOf(y: Double): Double = atan(sinh(PI * (1 - 2 * y))) * 180 / PI

    fun cell(degrees: Double): Int = floor(degrees / CELL_DEGREES).toInt()

    /** Feet covered by a whole world width at [lat]. */
    fun worldFeet(lat: Double): Double = EQUATOR_FEET * cos(lat * PI / 180)

    /** A round distance for the scale bar, no longer than [maxFeet], with its label. */
    fun scaleBar(maxFeet: Double): Pair<Double, String> {
        val steps = listOf(
            10 to "10 ft", 20 to "20 ft", 50 to "50 ft", 100 to "100 ft", 200 to "200 ft", 500 to "500 ft", 1000 to "1000 ft",
            2000 to "2000 ft", 2640 to "0.5 mi", 5280 to "1 mi", 10560 to "2 mi", 26400 to "5 mi", 52800 to "10 mi",
            264000 to "50 mi", 528000 to "100 mi", 2640000 to "500 mi",
        )
        val pick = steps.lastOrNull { it.first <= maxFeet } ?: steps.first()
        return pick.first.toDouble() to pick.second
    }
}
