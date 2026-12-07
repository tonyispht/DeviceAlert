package io.github.tonyispht.devicealert.core.guard

/** One device the guard can see right now. [key] is stable: the address, or a fingerprint for rotating addresses. */
data class GuardDevice(
    val key: String,
    val label: String,
    val rssi: Int,
    val tracker: Boolean = false,
    /** Fixed devices (not rotating, not a tracker) also describe the place you are in. */
    val fixed: Boolean = true,
)

enum class GuardKind { NEWCOMER, FOLLOWING, TRACKER, GROUP }

data class GuardAlert(val kind: GuardKind, val key: String, val label: String, val detail: String)

enum class GuardPhase { OFF, LEARNING, GUARDING }

data class GuardConfig(
    val learnSeconds: Int = GuardEngine.LEARN_SECONDS,
    val baselineAlert: Boolean = true,
    val follow: Boolean = true,
    val followPlaces: Int = 3,
    val followMinutes: Int = 20,
)

/**
 * Learns which devices are normally around, then flags newcomers, trackers and devices that keep turning up in different
 * places. Pure logic with times passed in; call [sample] about every [SAMPLE_SECONDS].
 */
class GuardEngine(var config: GuardConfig = GuardConfig(), baseline: Set<String> = emptySet()) {
    private class Track(val firstSeen: Long) {
        var lastSeen = firstSeen
        var samples = 0
        var alertedNew = false
        var alertedFollow = false
        var alertedTracker = false
        val places = LinkedHashSet<Int>()
        var firstFarPlace = 0L
    }

    private val known = HashSet<String>(baseline)
    private val tracks = HashMap<String, Track>()
    private val places = ArrayList<Set<String>>()
    private var currentPlace = -1
    private var startedAt = -1L
    private var learning = baseline.isEmpty()
    private var alertedGroup = false

    val baseline: Set<String> get() = known.toSet()
    val placeCount: Int get() = places.size
    val trackedCount: Int get() = tracks.size

    fun phase(nowMillis: Long): GuardPhase = when {
        startedAt < 0 -> GuardPhase.OFF
        learning -> GuardPhase.LEARNING
        else -> GuardPhase.GUARDING
    }

    fun start(nowMillis: Long, relearn: Boolean = false) {
        startedAt = nowMillis
        if (relearn) {
            known.clear()
            learning = true
        }
        tracks.clear()
        places.clear()
        alertedGroup = false
        currentPlace = -1
    }

    fun stop() {
        startedAt = -1
    }

    fun restartLearning(nowMillis: Long) = start(nowMillis, relearn = true)

    /** [wifi] are the nearby access point addresses; together with fixed devices they identify the place. */
    fun sample(nowMillis: Long, devices: List<GuardDevice>, wifi: Set<String>): List<GuardAlert> {
        if (startedAt < 0) return emptyList()
        val out = ArrayList<GuardAlert>()
        val near = devices.filter { it.rssi >= NEAR_DBM }
        if (learning) {
            near.forEach { if (!it.tracker) known += it.key }
            if (nowMillis - startedAt >= config.learnSeconds * 1000L) learning = false
            return out
        }
        val signature = HashSet<String>(wifi).apply { devices.filter { it.fixed && it.key in known }.forEach { add(it.key) } }
        val placeId = placeFor(signature)
        for ((key, t) in tracks.entries.toList()) if (nowMillis - t.lastSeen > FORGET_SECONDS * 1000L) tracks.remove(key)
        for (d in near) {
            val t = tracks.getOrPut(d.key) { Track(nowMillis) }
            t.lastSeen = nowMillis
            t.samples++
            if (placeId >= 0) t.places += placeId
            if (d.tracker && !t.alertedTracker && nowMillis - t.firstSeen >= SETTLE_SECONDS * 1000L && t.samples >= 3) {
                t.alertedTracker = true
                out += GuardAlert(GuardKind.TRACKER, d.key, d.label, "A tracker has stayed near for ${(nowMillis - t.firstSeen) / 60000} min")
            }
            if (config.baselineAlert && !d.tracker && d.key !in known && !t.alertedNew &&
                nowMillis - t.firstSeen >= SETTLE_SECONDS * 1000L && t.samples >= 3
            ) {
                t.alertedNew = true
                out += GuardAlert(GuardKind.NEWCOMER, d.key, d.label, "Not seen during learning; here for ${(nowMillis - t.firstSeen) / 60000} min")
            }
            if (config.follow && !t.alertedFollow && t.places.size >= config.followPlaces &&
                nowMillis - t.firstSeen >= config.followMinutes * 60_000L
            ) {
                t.alertedFollow = true
                out += GuardAlert(GuardKind.FOLLOWING, d.key, d.label, "Seen in ${t.places.size} different places over ${(nowMillis - t.firstSeen) / 60000} min")
            }
        }
        // Several devices that are not part of the usual surroundings and travel with you together.
        if (config.follow && !alertedGroup) {
            val together = near.filter { d ->
                val t = tracks[d.key] ?: return@filter false
                !d.tracker && d.key !in known && t.places.size >= config.followPlaces && nowMillis - t.firstSeen >= config.followMinutes * 60_000L
            }
            if (together.size >= 2) {
                alertedGroup = true
                out += GuardAlert(
                    GuardKind.GROUP, "group", "${together.size} devices moving with you",
                    together.joinToString(", ") { it.label }.take(120),
                )
            }
        }
        return out
    }

    private fun placeFor(signature: Set<String>): Int {
        if (signature.isEmpty()) return currentPlace
        var best = -1
        var bestScore = 0.0
        places.forEachIndexed { i, p ->
            val s = similarity(p, signature)
            if (s > bestScore) { bestScore = s; best = i }
        }
        currentPlace = if (best >= 0 && bestScore >= SAME_PLACE) best else { places += signature; places.size - 1 }
        return currentPlace
    }

    companion object {
        const val SAMPLE_SECONDS = 30
        const val SETTLE_SECONDS = 120
        const val LEARN_SECONDS = 180
        const val FORGET_SECONDS = 1800
        const val SAME_PLACE = 0.35
        const val NEAR_DBM = -85

        /** Jaccard similarity of two sets: shared over combined, 0..1. */
        fun similarity(a: Set<String>, b: Set<String>): Double {
            if (a.isEmpty() || b.isEmpty()) return 0.0
            val shared = a.count { it in b }
            return shared.toDouble() / (a.size + b.size - shared)
        }
    }
}
