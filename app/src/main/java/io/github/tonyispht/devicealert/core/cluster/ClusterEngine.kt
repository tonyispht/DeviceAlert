package io.github.tonyispht.devicealert.core.cluster

enum class Radio { BLUETOOTH, WIFI }

/** One thing heard nearby. [key] is stable for the same device or Wi-Fi network. [name] is the SSID for Wi-Fi. */
data class ClusterSignal(
    val key: String,
    val radio: Radio,
    val name: String?,
    val rssi: Int,
    val vendor: String? = null,
    /** Device type from the device database, for example "Smart lock". */
    val type: String? = null,
    val companyIds: Set<Int> = emptySet(),
    val serviceUuids: Set<String> = emptySet(),
)

enum class ClusterConfidence(val label: String) { LIKELY("Likely"), POSSIBLE("Possible") }

enum class ClusterGroup(val label: String) { SAFETY("Safety and privacy"), PLACES("Businesses and places"), OUTINGS("Out and about") }

/**
 * One kind of evidence. It counts when at least [minDevices] different devices match, and adds [points] once.
 * Every [required] clue of a cluster must be met, and if the cluster has [anchor] clues at least one of them must be.
 */
class Clue(
    val label: String,
    val points: Int,
    val anchor: Boolean = false,
    val required: Boolean = false,
    val minDevices: Int = 1,
    val match: (ClusterSignal) -> Boolean,
)

class ClusterDef(
    val id: String,
    val title: String,
    val group: ClusterGroup,
    /** Plain description of the evidence, shown in the app. */
    val looksFor: String,
    val clues: List<Clue>,
    val needPoints: Int,
    val likelyPoints: Int,
    /** How many different clues must be met; 2 means one kind of device is never enough. */
    val minClues: Int = 2,
    /** Weaker signals than this are too far away to count. */
    val minRssi: Int = ClusterEngine.NEAR_DBM,
    /** False for guesses that can never be better than "Possible". */
    val canBeLikely: Boolean = true,
)

data class ClusterEvidence(val clue: String, val device: String, val count: Int, val rssi: Int, val radio: Radio, val keys: List<String>)

data class ClusterHit(val def: ClusterDef, val confidence: ClusterConfidence, val evidence: List<ClusterEvidence>)

/** Keeps what was heard recently and works out which clusters it adds up to. Pure logic; times are passed in. Not thread-safe. */
class ClusterEngine(private val catalog: List<ClusterDef> = ClusterCatalog.all) {
    private class Heard(val signal: ClusterSignal, val atMillis: Long)

    private val heard = LinkedHashMap<String, Heard>()
    private val lastActive = HashMap<String, Long>()

    /** Keys of devices and networks the user said do not count, such as their own printer. */
    var ignored: Set<String> = emptySet()

    fun observe(signal: ClusterSignal, nowMillis: Long) {
        val before = heard.remove(signal.key)
        val old = before?.signal
        // A device does not put everything in every packet, so keep what earlier packets said.
        val merged = if (old == null) signal else signal.copy(
            name = signal.name?.takeIf { it.isNotBlank() } ?: old.name,
            vendor = signal.vendor ?: old.vendor,
            type = signal.type ?: old.type,
            companyIds = old.companyIds + signal.companyIds,
            serviceUuids = old.serviceUuids + signal.serviceUuids,
        )
        heard[signal.key] = Heard(merged, maxOf(nowMillis, before?.atMillis ?: nowMillis))
        if (heard.size > MAX_HEARD) heard.remove(heard.keys.first())
    }

    fun evaluate(nowMillis: Long): List<ClusterHit> {
        heard.values.removeAll {
            nowMillis - it.atMillis > if (it.signal.radio == Radio.WIFI) WIFI_WINDOW_MILLIS else BLUETOOTH_WINDOW_MILLIS
        }
        return catalog.mapNotNull { match(it) }.sortedWith(compareBy({ it.def.group.ordinal }, { it.confidence.ordinal }))
    }

    private fun match(def: ClusterDef): ClusterHit? {
        val near = heard.values.map { it.signal }.filter { it.rssi >= def.minRssi && it.key !in ignored }
        if (near.isEmpty()) return null
        val used = HashSet<String>() // one device is evidence for one clue only
        val met = ArrayList<Clue>()
        val evidence = ArrayList<ClusterEvidence>()
        for (clue in def.clues) {
            val found = near.filter { it.key !in used && clue.match(it) }
            if (found.size < clue.minDevices) continue
            found.forEach { used += it.key }
            met += clue
            val best = found.maxBy { it.rssi }
            val label = best.name?.takeIf { it.isNotBlank() } ?: best.vendor ?: best.type ?: best.key
            evidence += ClusterEvidence(clue.label, label, found.size, best.rssi, best.radio, found.map { it.key })
        }
        if (met.size < def.minClues) return null
        if (def.clues.any { it.required && it !in met }) return null
        if (def.clues.any { it.anchor } && met.none { it.anchor }) return null
        val points = met.sumOf { it.points }
        if (points < def.needPoints) return null
        val confidence = if (def.canBeLikely && points >= def.likelyPoints) ClusterConfidence.LIKELY else ClusterConfidence.POSSIBLE
        return ClusterHit(def, confidence, evidence)
    }

    /** The hits that are new: not seen at all, or gone for [REARM_MILLIS] and back again. */
    fun newAlerts(hits: List<ClusterHit>, nowMillis: Long): List<ClusterHit> {
        val fresh = hits.filter { hit -> lastActive[hit.def.id].let { it == null || nowMillis - it > REARM_MILLIS } }
        hits.forEach { lastActive[it.def.id] = nowMillis }
        return fresh
    }

    /** Forgets what was heard. Which clusters already alerted is kept, so a restart does not repeat them. */
    fun clear() = heard.clear()

    companion object {
        const val NEAR_DBM = -85
        const val BLUETOOTH_WINDOW_MILLIS = 90_000L
        const val WIFI_WINDOW_MILLIS = 180_000L
        const val REARM_MILLIS = 600_000L
        private const val MAX_HEARD = 600
    }
}
