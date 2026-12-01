package io.github.tonyispht.devicealert.core

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

/** One spot on a walk: where the phone was and how strong the device's signal was there (smoothed dBm). */
data class TrackPoint(val lat: Double, val lon: Double, val rssi: Double)

/** Pure maths for the Locate walk map: a track of GPS fixes with signal strength, drawn without map tiles, north up. */
object TrackMap {
    const val MAX_POINTS = 500
    const val MIN_STEP_METERS = 1.5
    const val MAX_ACCURACY_METERS = 25f
    private const val METERS_PER_DEGREE = 111_320.0

    /** East and north offset in metres of [p] from [origin]. Good for the few hundred metres of a search. */
    fun offset(origin: TrackPoint, p: TrackPoint): Pair<Double, Double> {
        val north = (p.lat - origin.lat) * METERS_PER_DEGREE
        val east = (p.lon - origin.lon) * METERS_PER_DEGREE * cos(Math.toRadians(origin.lat))
        return east to north
    }

    /** A new fix is added when it is accurate enough and the phone has moved far enough from the last point. */
    fun shouldAdd(last: TrackPoint?, next: TrackPoint, accuracyMeters: Float?): Boolean {
        if (accuracyMeters != null && accuracyMeters > MAX_ACCURACY_METERS) return false
        if (last == null) return true
        val (e, n) = offset(last, next)
        return hypot(e, n) >= MIN_STEP_METERS
    }

    /** The place the signal was strongest: the average of the (up to) three strongest points, weighted by closeness in dBm. */
    fun strongestSpot(points: List<TrackPoint>): TrackPoint? {
        if (points.isEmpty()) return null
        val top = points.sortedByDescending { it.rssi }.take(3)
        val best = top.first().rssi
        val weights = top.map { 1.0 / (1.0 + (best - it.rssi)) }
        val total = weights.sum()
        return TrackPoint(
            lat = top.indices.sumOf { top[it].lat * weights[it] } / total,
            lon = top.indices.sumOf { top[it].lon * weights[it] } / total,
            rssi = best,
        )
    }

    /** Straight-line distance in metres and compass bearing in degrees (0 = north, clockwise) from [from] to [to]. */
    fun distanceAndBearing(from: TrackPoint, to: TrackPoint): Pair<Double, Double> {
        val (e, n) = offset(from, to)
        val bearing = (Math.toDegrees(atan2(e, n)) + 360.0) % 360.0
        return hypot(e, n) to bearing
    }

    /**
     * Positions for drawing in a box of [width] by [height] with [pad] margin, north up, with equal scale on both axes.
     * Each result is (x, y) with y growing downward. Returns an empty list for no points; a single point sits in the middle.
     */
    fun layout(points: List<TrackPoint>, width: Double, height: Double, pad: Double): List<Pair<Double, Double>> {
        if (points.isEmpty()) return emptyList()
        val origin = points.first()
        val offsets = points.map { offset(origin, it) }
        val minE = offsets.minOf { it.first }; val maxE = offsets.maxOf { it.first }
        val minN = offsets.minOf { it.second }; val maxN = offsets.maxOf { it.second }
        val spanE = (maxE - minE).coerceAtLeast(5.0)
        val spanN = (maxN - minN).coerceAtLeast(5.0)
        val scale = minOf((width - 2 * pad) / spanE, (height - 2 * pad) / spanN)
        val cx = (minE + maxE) / 2
        val cy = (minN + maxN) / 2
        return offsets.map { (e, n) -> (width / 2 + (e - cx) * scale) to (height / 2 - (n - cy) * scale) }
    }

    fun compassName(degrees: Double): String {
        val names = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        return names[(((degrees % 360 + 360) % 360 + 22.5) / 45).toInt() % 8]
    }
}
