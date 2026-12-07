package io.github.tonyispht.devicealert.core

import io.github.tonyispht.devicealert.core.devicedb.Reading

/** The numeric values kept in sensor history. Temperature is stored in °C. */
enum class SensorKind(val label: String, val unit: String) {
    TEMP("Temperature", "°C"),
    HUMIDITY("Humidity", "%"),
    PRESSURE("Pressure", "hPa"),
    BATTERY("Battery", "%");

    companion object {
        fun parse(name: String?) = entries.firstOrNull { it.name == name }
    }
}

/** Turning decoded advertisements into numbers to store, and thinning stored numbers for drawing. */
object SensorHistory {
    const val MIN_INTERVAL_MILLIS = 60_000L
    const val MAX_AGE_MILLIS = 7L * 24 * 60 * 60 * 1000
    const val MAX_ROWS = 200_000

    /** The first number in a reading such as "21.4 °C (70.5 °F)" or "61.0 %". Null when there is none. */
    fun firstNumber(value: String): Double? =
        Regex("-?\\d+(?:\\.\\d+)?").find(value)?.value?.toDoubleOrNull()

    fun extract(readings: List<Reading>): Map<SensorKind, Double> {
        val out = LinkedHashMap<SensorKind, Double>()
        for (r in readings) {
            val kind = when (r.label) {
                "Temperature" -> SensorKind.TEMP
                "Humidity" -> SensorKind.HUMIDITY
                "Pressure" -> SensorKind.PRESSURE
                "Battery" -> SensorKind.BATTERY
                else -> null
            } ?: continue
            if (kind in out) continue
            firstNumber(r.value)?.let { out[kind] = it }
        }
        return out
    }

    /** At most one stored sample per device and kind each [MIN_INTERVAL_MILLIS]. */
    fun shouldRecord(lastRecordedMillis: Long?, now: Long): Boolean =
        lastRecordedMillis == null || now - lastRecordedMillis >= MIN_INTERVAL_MILLIS || now < lastRecordedMillis

    /** Keeps at most [max] points, always the first and last, evenly spaced between. */
    fun <T> thin(points: List<T>, max: Int): List<T> {
        if (max < 2 || points.size <= max) return points
        val step = (points.size - 1).toDouble() / (max - 1)
        return (0 until max).map { points[Math.round(it * step).toInt().coerceAtMost(points.size - 1)] }
    }

    /**
     * True when a weather value was heard in the last [MIN_INTERVAL_MILLIS]. Keys are "address|KIND". A battery level
     * on its own does not count: many devices that are not sensors send one.
     */
    fun anyLive(latest: Map<String, Pair<Double, Long>>, nowMillis: Long): Boolean =
        latest.any { (key, value) -> !key.endsWith("|" + SensorKind.BATTERY.name) && nowMillis - value.second < MIN_INTERVAL_MILLIS }

    fun celsiusToFahrenheit(c: Double) = c * 9 / 5 + 32
}

enum class SensorOp(val label: String) { ABOVE("goes above"), BELOW("drops below"), STALE("stops reporting for") }

/** One alert rule on a sensor device. [threshold] is °C, %, hPa, or minutes for [SensorOp.STALE]. */
data class SensorRule(
    val id: Long,
    val address: String,
    val deviceLabel: String,
    val kind: SensorKind,
    val op: SensorOp,
    val threshold: Double,
    val enabled: Boolean = true,
)

object SensorRules {
    const val FIRST_ENTRY_ID = -2000L

    /** Negative ids keep a sensor alert apart from the watch list and the category rules (those use -1000 and below by category). */
    fun entryIdFor(ruleId: Long) = FIRST_ENTRY_ID - 1000 - ruleId

    /**
     * Whether [rule] is broken now. [latest] is the newest value and [ageMillis] how long ago it arrived; either may be
     * null when nothing has been heard yet. A rule never fires before the first reading of its device, except STALE which needs one to compare against.
     */
    fun violated(rule: SensorRule, latest: Double?, ageMillis: Long?): Boolean {
        if (!rule.enabled) return false
        return when (rule.op) {
            SensorOp.ABOVE -> latest != null && ageMillis != null && ageMillis < SensorHistory.MIN_INTERVAL_MILLIS * 5 && latest > rule.threshold
            SensorOp.BELOW -> latest != null && ageMillis != null && ageMillis < SensorHistory.MIN_INTERVAL_MILLIS * 5 && latest < rule.threshold
            SensorOp.STALE -> ageMillis != null && ageMillis > rule.threshold * 60_000
        }
    }

    fun describe(rule: SensorRule, latest: Double?): String {
        val unit = if (rule.op == SensorOp.STALE) "min" else rule.kind.unit
        val base = if (rule.op == SensorOp.STALE) "no reading for more than ${fmt(rule.threshold)} $unit"
        else "${rule.kind.label.lowercase()} ${rule.op.label} ${fmt(rule.threshold)} $unit" + (latest?.let { " (now ${fmt(it)} $unit)" } ?: "")
        return base
    }

    private fun fmt(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else "%.1f".format(v)
}
