package io.github.tonyispht.devicealert.core.guard

/** One device the guard can see right now. [key] is stable: the address, or a fingerprint for rotating addresses. */
data class GuardDevice(
    val key: String,
    val label: String,
    val rssi: Int,
    val tracker: Boolean = false,
    /** Fixed devices (not rotating, not a tracker) also describe the place you are in. */
    val fixed: Boolean = true,
    /** The address it was last heard with, for "This is mine" and Locate. */
    val address: String = key,
    /** The user's own device: never warned about, and it travels with you so it says nothing about the place. */
    val mine: Boolean = false,
    /** Hidden by the user: never warned about. */
    val hidden: Boolean = false,
)

enum class GuardKind { NEWCOMER, FOLLOWING, TRACKER, GROUP }

data class GuardAlert(
    val kind: GuardKind,
    val key: String,
    val label: String,
    val detail: String,
    /** Real addresses of the devices behind the alert. */
    val addresses: List<String> = emptyList(),
)

enum class GuardPhase { OFF, LEARNING, GUARDING }

data class GuardConfig(
    val learnSeconds: Int = GuardEngine.LEARN_SECONDS,
    val baselineAlert: Boolean = true,
    val follow: Boolean = true,
    val followPlaces: Int = 3,
    val followMinutes: Int = 20,
)

/**
 * Learns what is normal at the places the user teaches it, then flags newcomers there, and trackers and devices that keep
 * turning up in different places. Pure logic with times passed in; call [sample] about every [SAMPLE_SECONDS].
 */
class GuardEngine(var config: GuardConfig = GuardConfig(), places: List<SavedPlace> = emptyList()) {
    private class Track(val firstSeen: Long) {
        var lastSeen = firstSeen
        var samples = 0
        var alertedNew = false
        var alertedFollow = false
        var alertedTracker = false
        val places = LinkedHashSet<Int>()
    }

    private class Learning(val id: Int, val name: String) {
        var startedAt = -1L
        var lastAt = -1L
        val wifi = HashSet<String>()
        val anchors = HashSet<String>()
        val usual = HashSet<String>()
    }

    val book = PlaceBook(places)
    private val tracks = HashMap<String, Track>()
    private var startedAt = -1L
    private var learning: Learning? = null
    private var alertedGroup = false

    val trackedCount: Int get() = tracks.size
    val learningName: String? get() = learning?.name

    fun phase(): GuardPhase = when {
        startedAt < 0 -> GuardPhase.OFF
        learning != null -> GuardPhase.LEARNING
        else -> GuardPhase.GUARDING
    }

    /** Starts guarding. With no places taught yet, the current one is learned first. */
    fun start(nowMillis: Long) {
        startedAt = nowMillis
        tracks.clear()
        book.forgetVisits()
        alertedGroup = false
        learning = null
        if (book.saved.isEmpty()) learn(DEFAULT_PLACE)
    }

    fun stop() {
        startedAt = -1
        learning = null
    }

    /** Learns where you are now. A name that already exists is learned again; the place you are in is updated. */
    fun learn(name: String) {
        if (startedAt < 0) return
        val clean = name.trim().ifEmpty { DEFAULT_PLACE }.take(MAX_NAME)
        val existing = book.saved.firstOrNull { it.name.equals(clean, ignoreCase = true) }
        learning = Learning(existing?.id ?: book.nextSavedId(), clean)
    }

    /** [wifi] are the nearby access point addresses; together with fixed devices they identify the place. */
    fun sample(nowMillis: Long, devices: List<GuardDevice>, wifi: Set<String>): List<GuardAlert> {
        if (startedAt < 0) return emptyList()
        val near = devices.filter { it.rssi >= NEAR_DBM }
        val anchors = anchorsOf(devices)
        learning?.let { l ->
            if (wifi.isEmpty() && anchors.isEmpty() && near.isEmpty()) return emptyList()
            // The clock starts with the first thing heard, and starts over after a break: you may be somewhere else.
            if (l.startedAt < 0 || nowMillis - l.lastAt > LEARN_GAP_SECONDS * 1000L) {
                l.startedAt = nowMillis
                l.wifi.clear()
                l.anchors.clear()
                l.usual.clear()
            }
            l.lastAt = nowMillis
            l.wifi += wifi
            l.anchors += anchors
            near.forEach { if (!it.tracker) l.usual += it.key }
            if (nowMillis - l.startedAt >= config.learnSeconds * 1000L) {
                book.put(SavedPlace(l.id, l.name, l.wifi.toSet(), l.anchors.toSet(), l.usual.toSet()))
                learning = null
            }
            return emptyList()
        }
        val fix = book.locate(nowMillis, wifi, anchors)
        val usualHere = book.saved.firstOrNull { it.id == fix?.id }?.usual.orEmpty()
        val usualAnywhere = book.saved.flatMapTo(HashSet()) { it.usual }
        val out = ArrayList<GuardAlert>()
        for ((key, t) in tracks.entries.toList()) if (nowMillis - t.lastSeen > FORGET_SECONDS * 1000L) tracks.remove(key)
        for (d in near) {
            if (d.mine || d.hidden) continue
            val t = tracks.getOrPut(d.key) { Track(nowMillis) }
            t.lastSeen = nowMillis
            t.samples++
            if (fix != null) t.places += fix.id
            val age = nowMillis - t.firstSeen
            val settled = age >= SETTLE_SECONDS * 1000L && t.samples >= 3
            if (d.tracker) {
                // A tag that only sits in one place is usually somebody's own. Warn once it has moved with you, or,
                // somewhere you have not taught (or when places cannot be told apart), after a long time.
                val moved = t.places.size >= 2 && age >= TRACKER_MOVED_SECONDS * 1000L
                val lingering = fix?.saved != true && age >= TRACKER_LINGER_SECONDS * 1000L
                if (!t.alertedTracker && settled && (moved || lingering)) {
                    t.alertedTracker = true
                    val why = if (moved) "A tracker has been with you in ${t.places.size} places for ${age / 60000} min"
                    else "A tracker has stayed near for ${age / 60000} min"
                    out += GuardAlert(GuardKind.TRACKER, d.key, d.label, why, listOf(d.address))
                }
            } else if (config.baselineAlert && settled && !t.alertedNew && fix?.saved == true &&
                d.key !in usualHere && d.key !in usualAnywhere
            ) {
                t.alertedNew = true
                out += GuardAlert(GuardKind.NEWCOMER, d.key, d.label, "Not normally at ${fix.name}; here for ${age / 60000} min", listOf(d.address))
            }
            if (config.follow && !t.alertedFollow && d.key !in usualAnywhere && t.places.size >= config.followPlaces &&
                age >= config.followMinutes * 60_000L
            ) {
                t.alertedFollow = true
                out += GuardAlert(GuardKind.FOLLOWING, d.key, d.label, "Seen in ${t.places.size} different places over ${age / 60000} min", listOf(d.address))
            }
        }
        // Several devices that are not part of the usual surroundings and travel with you together.
        if (config.follow && !alertedGroup) {
            val together = near.filter { d ->
                val t = tracks[d.key] ?: return@filter false
                !d.tracker && !d.mine && !d.hidden && d.key !in usualAnywhere && t.places.size >= config.followPlaces &&
                    nowMillis - t.firstSeen >= config.followMinutes * 60_000L
            }
            if (together.size >= 2) {
                alertedGroup = true
                out += GuardAlert(
                    GuardKind.GROUP, "group", "${together.size} devices moving with you",
                    together.joinToString(", ") { it.label }.take(120), together.map { it.address },
                )
            }
        }
        return out
    }

    /** Keeps track of the place only, for the tracker alert while the guard itself is off. */
    fun locate(nowMillis: Long, devices: List<GuardDevice>, wifi: Set<String>): PlaceFix? =
        book.locate(nowMillis, wifi, anchorsOf(devices))

    private fun anchorsOf(devices: List<GuardDevice>): Set<String> =
        devices.filter { it.fixed && !it.tracker && !it.mine }.mapTo(HashSet()) { it.key }

    companion object {
        const val SAMPLE_SECONDS = 30
        const val SETTLE_SECONDS = 120
        const val LEARN_SECONDS = 180
        const val FORGET_SECONDS = 1800
        const val TRACKER_MOVED_SECONDS = 600
        const val TRACKER_LINGER_SECONDS = 1800
        const val NEAR_DBM = -85
        const val LEARN_GAP_SECONDS = 600
        const val MAX_NAME = 30
        const val DEFAULT_PLACE = "Home"
    }
}
