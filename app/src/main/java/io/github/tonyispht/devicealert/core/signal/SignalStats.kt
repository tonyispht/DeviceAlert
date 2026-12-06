package io.github.tonyispht.devicealert.core.signal

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The numbers behind the analysis page: last-minute signal spread, advertising interval and a link-quality score. */
data class SignalStats(
    val mean: Double,
    val sd: Double,
    val low: Int,
    val high: Int,
    /** Median gap between packets in seconds, or null while not enough were heard. */
    val medianInterval: Double?,
    /** Median absolute deviation of the gaps, in seconds; null with fewer than 5 gaps. */
    val spread: Double?,
    val kind: String,
    val strength: Double,
    val stability: Double,
    val freshness: Double,
    val rate: Double,
    val score: Int,
    val grade: String,
    val stabilityWord: String,
)

object SignalStatsCalc {
    private const val WINDOW_MILLIS = 60_000L

    fun compute(s: SignalSnapshot, nowMillis: Long, staleMillis: Long): SignalStats {
        val recent = s.samples.filter { nowMillis - it.timeMillis <= WINDOW_MILLIS }.map { it.rssi }.ifEmpty { listOf(s.rssi) }
        val n = recent.size
        val mean = recent.sum().toDouble() / n
        val sd = sqrt(recent.sumOf { (it - mean) * (it - mean) } / n)
        val sorted = s.intervals.sorted()
        val median = if (sorted.isEmpty()) null else sorted[sorted.size / 2]
        val mad = if (sorted.size >= 5 && median != null) sorted.map { abs(it - median) }.sorted().let { it[it.size / 2] } else null
        val stale = maxOf(1.0, staleMillis / 1000.0)
        fun clamp(v: Double) = v.coerceIn(0.0, 1.0)
        val strength = clamp((s.smoothRssi + 100) / 60)
        val stability = clamp(1 - sd / 10)
        val ageSeconds = (nowMillis - s.lastSeenMillis) / 1000.0
        val fresh = clamp(1 - ageSeconds / stale)
        val rate = clamp(s.rate(nowMillis) / 8)
        val score = (100 * (0.4 * strength + 0.3 * stability + 0.2 * fresh + 0.1 * rate)).roundToInt()
        return SignalStats(
            mean = mean, sd = sd, low = recent.min(), high = recent.max(),
            medianInterval = median, spread = mad, kind = intervalKind(median),
            strength = strength, stability = stability, freshness = fresh, rate = rate,
            score = score, grade = grade(score), stabilityWord = stabilityWord(sd),
        )
    }

    fun intervalKind(median: Double?): String = when {
        median == null -> "-"
        median < 0.03 -> "very fast burst"
        median < 0.15 -> "fast (audio / input style)"
        median < 0.5 -> "normal"
        median < 1.5 -> "relaxed (beacon / sensor style)"
        else -> "slow (battery saver)"
    }

    fun grade(score: Int): String = when {
        score >= 80 -> "A"
        score >= 65 -> "B"
        score >= 50 -> "C"
        score >= 35 -> "D"
        else -> "F"
    }

    fun stabilityWord(sd: Double): String = when {
        sd < 2 -> "ROCK SOLID"
        sd < 4 -> "STEADY"
        sd < 7 -> "CHOPPY"
        else -> "ERRATIC"
    }

    /** 14 bins of 5 dBm from -100 to -30: how many samples fell in each. */
    fun rssiHistogram(samples: List<SignalSample>, bins: Int = 14): IntArray {
        val counts = IntArray(bins)
        for (s in samples) counts[((s.rssi + 100) / 5).coerceIn(0, bins - 1)]++
        return counts
    }

    val INTERVAL_EDGES_MS: List<Triple<Double, Double, String>> = listOf(
        Triple(0.0, 20.0, "<20 ms"), Triple(20.0, 50.0, "20-50"), Triple(50.0, 100.0, "50-100"),
        Triple(100.0, 200.0, "100-200"), Triple(200.0, 500.0, "200-500"), Triple(500.0, 1000.0, "0.5-1 s"),
        Triple(1000.0, 2000.0, "1-2 s"), Triple(2000.0, 1e12, ">2 s"),
    )

    /** How many gaps fell in each of [INTERVAL_EDGES_MS]. */
    fun intervalHistogram(intervalsSeconds: List<Double>): IntArray {
        val counts = IntArray(INTERVAL_EDGES_MS.size)
        for (v in intervalsSeconds) {
            val ms = v * 1000
            val i = INTERVAL_EDGES_MS.indexOfFirst { ms >= it.first && ms < it.second }
            if (i >= 0) counts[i]++
        }
        return counts
    }
}
