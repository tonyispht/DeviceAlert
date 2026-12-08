package io.github.tonyispht.devicealert.core.devicedb

import io.github.tonyispht.devicealert.core.MacAddress

/** What a scan result tells us. Manufacturer data is hex without spaces, keyed by Bluetooth company id. */
data class AdvertisementInfo(
    val address: String,
    val name: String?,
    val manufacturerHex: Map<Int, String> = emptyMap(),
    val serviceUuids: List<String> = emptyList(),
    /** Model number read from the device over a connection (Device Information service), when known. */
    val model: String? = null,
)

enum class AddressKind { PUBLIC, RANDOM, UNKNOWN }

enum class Confidence { KNOWN, LIKELY }

/** The best guess for a device, with the clues behind it. Never proof of identity. */
data class DeviceIdentity(
    val vendor: String?,
    val type: String?,
    val model: String?,
    val confidence: Confidence?,
    val addressKind: AddressKind,
    val clues: List<String>,
) {
    /** Short label for lists: the specific model if known, else the device type, else the vendor. */
    val title: String? get() = model ?: type ?: vendor
}

/** One possible answer to "What's this device?", with the evidence it rests on. [score] orders them, 0 to 100. */
data class DeviceSuggestion(val type: String, val model: String?, val confidence: Confidence, val reason: String, val score: Int) {
    val title: String get() = model ?: type
}

class FingerprintRule(val kind: String, val pattern: String, val type: String, val model: String, val confidence: Confidence)

/** Combines the vendor registry, Bluetooth SIG numbers and the hand-written rules. All lookups are offline. */
class DeviceIdentifier(
    private val oui: OuiTable,
    private val companies: Map<Int, String>,
    private val services: Map<String, String>,
    rules: List<FingerprintRule>,
    val meta: Map<String, String> = emptyMap(),
) {
    /** The rules grouped by kind. Rules the user taught the app come first, so they win over built-in ones. */
    private class Index(rules: List<FingerprintRule>) {
        val companyData = rules.filter { it.kind == "company_data" }
        val companyRules = rules.filter { it.kind == "company" }.groupBy { it.pattern.lowercase() }.mapValues { it.value.first() }
        val serviceRules = rules.filter { it.kind == "service" }.groupBy { it.pattern.lowercase() }.mapValues { it.value.first() }
        val comboRules = rules.filter { it.kind == "combo" }.map { r -> r to r.pattern.lowercase().split("+").map { it.trim() }.filter { it.isNotEmpty() } }.filter { it.second.size >= 2 }
        val ouiRules = rules.filter { it.kind == "oui" }
        val vendorRules = rules.filter { it.kind == "vendor" }
        val nameRules = rules.filter { it.kind == "name" }
    }

    private var baseRules: List<FingerprintRule> = rules
    private var userRules: List<FingerprintRule> = emptyList()
    @Volatile private var index = Index(userRules + baseRules)

    /** Goes up every time the rules change, so screens can refresh what they show. */
    val revision = kotlinx.coroutines.flow.MutableStateFlow(0)

    @Synchronized
    fun setUserRules(rules: List<FingerprintRule>) {
        userRules = rules
        rebuild()
    }

    /** Replaces the built-in rules, for example with a newer file the user downloaded. */
    @Synchronized
    fun setBaseRules(rules: List<FingerprintRule>) {
        baseRules = rules
        rebuild()
    }

    /** Every device type the rules can give a device, sorted. The collection checklist compares against this. */
    @Synchronized
    fun knownTypes(): List<String> =
        (userRules + baseRules).map { it.type.trim() }.filter { it.isNotEmpty() && it != "-" }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

    val baseRuleCount: Int get() = baseRules.size
    val userRuleCount: Int get() = userRules.size

    private fun rebuild() {
        index = Index(userRules + baseRules)
        cache.clear()
        revision.value = revision.value + 1
    }

    private val cache = object : LinkedHashMap<AdvertisementInfo, DeviceIdentity>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<AdvertisementInfo, DeviceIdentity>?) = size > 512
    }

    @Synchronized
    fun identify(ad: AdvertisementInfo): DeviceIdentity = cache.getOrPut(ad) { FindHub.refine(FindMy.refine(compute(ad), ad.manufacturerHex), ad.serviceUuids) }

    fun serviceName(uuid: String): String? = services[uuid.lowercase()]

    /**
     * Every database rule that fits what is known about the device, best first, plus rules whose name is close to the
     * advertised name (a typo or a different model number). More generous than [identify], which keeps only the first match.
     */
    fun suggest(ad: AdvertisementInfo, limit: Int = 6): List<DeviceSuggestion> {
        val ix = index
        val companyData = ix.companyData; val companyRules = ix.companyRules; val serviceRules = ix.serviceRules
        val ouiRules = ix.ouiRules; val vendorRules = ix.vendorRules; val nameRules = ix.nameRules
        val out = ArrayList<DeviceSuggestion>()
        ad.model?.let { m -> ModelNames.lookup(m)?.let { (friendly, t) -> out += DeviceSuggestion(t, friendly, Confidence.KNOWN, "Its model number is $m", 98) } }
        val haveSvc = ad.serviceUuids.map { it.lowercase() }.toSet()
        fun add(r: FingerprintRule, reason: String, score: Int) {
            out += DeviceSuggestion(r.type, r.model.takeIf { it != "-" }, r.confidence, reason, if (r.confidence == Confidence.KNOWN) score else score - 5)
        }
        ix.comboRules.filter { (_, parts) -> haveSvc.containsAll(parts) }.forEach { (r, _) -> add(r, "It offers services ${r.pattern} together", 75) }
        val mac = MacAddress.normalize(ad.address)?.let { runCatching { it.replace(":", "").toLong(16) }.getOrNull() }
        val firstByte = mac?.let { ((it ushr 40) and 0xFF).toInt() }
        if (mac != null && firstByte != null && firstByte and 0x03 == 0) {
            val hex = "%012X".format(mac)
            ouiRules.filter { hex.startsWith(it.pattern.uppercase()) }.forEach { add(it, "Its address starts with ${it.pattern}", 85) }
        }
        for ((id, data) in ad.manufacturerHex) {
            val idHex = "%04x".format(id)
            companyData.filter { r ->
                val (rid, rdata) = r.pattern.lowercase().split(":", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                rid == idHex && data.lowercase().startsWith(rdata)
            }.forEach { add(it, "Its broadcast data starts like this kind of device (${it.pattern})", 90) }
            companyRules[idHex]?.let { add(it, "It broadcasts company id $idHex", 70) }
        }
        for (uuid in ad.serviceUuids) serviceRules[uuid.lowercase()]?.let { add(it, "It offers service ${uuid.lowercase()}", 60) }
        val lowerName = ad.name?.lowercase()
        if (lowerName != null) {
            nameRules.filter { lowerName.contains(it.pattern) }.forEach { add(it, "Its name contains '${it.pattern}'", 80) }
            val tokens = lowerName.split(Regex("[^a-z0-9]+")).filter { it.length >= 4 }
            nameRules.filter { !lowerName.contains(it.pattern) && it.pattern.length >= 5 }.forEach { r ->
                val close = tokens.firstOrNull { t -> editDistance(t, r.pattern.filter { c -> c.isLetterOrDigit() }) <= 1 }
                if (close != null) add(r, "Its name '$close' is close to '${r.pattern}'", 40)
            }
        }
        val vendors = listOfNotNull(ad.manufacturerHex.keys.mapNotNull { companies[it] }.firstOrNull())
        val vendorText = vendors.joinToString(" | ").lowercase()
        if (vendorText.isNotEmpty()) vendorRules.filter { vendorText.contains(it.pattern) }.forEach { add(it, "Made by a company matching '${it.pattern}'", 30) }
        return out.groupBy { it.type + "|" + it.model }.map { (_, v) -> v.maxBy { it.score } }
            .sortedByDescending { it.score }.take(limit)
    }

    private fun editDistance(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 1) return 2
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            dp[i][j] = minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        return dp[a.length][b.length]
    }

    fun companyName(id: Int): String? = companies[id]

    /**
     * Registered vendor of a Wi-Fi or Bluetooth hardware address, or null for an unknown or locally administered
     * (randomized) address. Used for Wi-Fi access points, whose BSSID is usually the real hardware address.
     */
    fun vendorOf(address: String): String? {
        val mac = MacAddress.normalize(address)?.let { runCatching { it.replace(":", "").toLong(16) }.getOrNull() } ?: return null
        val firstByte = ((mac ushr 40) and 0xFF).toInt()
        if (firstByte and 0x03 != 0) return null
        return oui.lookup(mac)
    }

    private fun compute(ad: AdvertisementInfo): DeviceIdentity {
        val ix = index
        val companyData = ix.companyData; val companyRules = ix.companyRules; val serviceRules = ix.serviceRules
        val ouiRules = ix.ouiRules; val vendorRules = ix.vendorRules; val nameRules = ix.nameRules
        val clues = ArrayList<String>()
        val mac = MacAddress.normalize(ad.address)?.let { runCatching { it.replace(":", "").toLong(16) }.getOrNull() }
        val firstByte = mac?.let { ((it ushr 40) and 0xFF).toInt() }

        // A real IEEE address has both low bits of its first byte clear. Random BLE addresses often do not.
        var kind = AddressKind.UNKNOWN
        var vendor: String? = null
        if (mac != null && firstByte != null) {
            if (firstByte and 0x03 != 0) {
                kind = AddressKind.RANDOM
                clues += "Randomized address: no vendor information in it"
            } else {
                val found = oui.lookup(mac)
                if (found != null) {
                    kind = AddressKind.PUBLIC
                    vendor = found
                    clues += "Address registered to $found (IEEE)"
                } else {
                    kind = AddressKind.RANDOM
                    clues += "Address is not in the IEEE registry (probably randomized)"
                }
            }
        }

        ad.manufacturerHex.forEach { (id, data) -> clues += "Manufacturer data %04x: %s%s".format(id, RawAdv.spaced(data.take(24)), if (data.length > 24) " …" else "") }
        val companyNames = ad.manufacturerHex.keys.mapNotNull { companies[it] }
        companyNames.forEach { clues += "Advertises as $it (Bluetooth company)" }
        if (vendor == null) vendor = companyNames.firstOrNull()

        var type: String? = null
        var model: String? = null
        var confidence: Confidence? = null
        fun take(rule: FingerprintRule, why: String) {
            if (type != null) return
            type = rule.type
            model = rule.model.takeIf { it != "-" }
            confidence = rule.confidence
            clues += why
        }

        // A model number read from the device is the strongest clue there is.
        ad.model?.let { m ->
            ModelNames.lookup(m)?.let { (friendly, mtype) ->
                take(FingerprintRule("model", m, mtype, friendly, Confidence.KNOWN), "Model number $m: $friendly")
            }
        }
        if (kind == AddressKind.PUBLIC && mac != null) {
            val hex = "%012X".format(mac)
            ouiRules.firstOrNull { hex.startsWith(it.pattern.uppercase()) }?.let { take(it, "Address prefix rule: ${it.pattern}") }
        }
        for ((id, data) in ad.manufacturerHex) {
            val idHex = "%04x".format(id)
            companyData.firstOrNull { r ->
                val (rid, rdata) = r.pattern.lowercase().split(":", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                rid == idHex && data.lowercase().startsWith(rdata)
            }?.let { take(it, "Advertisement data ${it.pattern} matched: ${it.model}") }
            companyRules[idHex]?.let { take(it, "Company id $idHex matched: ${it.model}") }
        }
        for (uuid in ad.serviceUuids) {
            val key = uuid.lowercase()
            services[key]?.let { clues += "Service: $it" }
            serviceRules[key]?.let { take(it, "Service $key matched: ${it.model}") }
        }
        val have = ad.serviceUuids.map { it.lowercase() }.toSet()
        ix.comboRules.firstOrNull { (_, parts) -> have.containsAll(parts) }?.let { (r, _) -> take(r, "Services ${r.pattern} together: ${r.model}") }
        val lowerName = ad.name?.lowercase()
        if (lowerName != null) {
            nameRules.firstOrNull { lowerName.contains(it.pattern) }?.let { take(it, "Name contains '${it.pattern}': ${it.model}") }
        }
        val vendorText = listOfNotNull(vendor, *companyNames.toTypedArray()).joinToString(" | ").lowercase()
        if (vendorText.isNotEmpty()) {
            vendorRules.firstOrNull { vendorText.contains(it.pattern) }?.let { take(it, "Vendor contains '${it.pattern}': ${it.type.lowercase()}") }
        }
        return DeviceIdentity(vendor, type, model, confidence, kind, clues)
    }

    companion object {
        /** Parses fingerprints.tsv. Lines starting with # and malformed lines are skipped. */
        fun parseRules(text: String): List<FingerprintRule> = text.lineSequence().mapNotNull { line ->
            if (line.isBlank() || line.startsWith("#")) return@mapNotNull null
            val p = line.split("\t")
            if (p.size < 5) return@mapNotNull null
            FingerprintRule(p[0], p[1], p[2], p[3], if (p[4].trim() == "H") Confidence.KNOWN else Confidence.LIKELY)
        }.toList()

        fun parseTsv(text: String): List<Pair<String, String>> = text.lineSequence().mapNotNull { line ->
            val i = line.indexOf('\t')
            if (i <= 0) null else line.substring(0, i) to line.substring(i + 1)
        }.toList()

        fun parseMeta(text: String): Map<String, String> = text.lineSequence().mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) null else line.substring(0, i) to line.substring(i + 1)
        }.toMap()

        fun fromData(ouiBytes: ByteArray, companiesTsv: String, servicesTsv: String, rulesTsv: String, metaText: String = ""): DeviceIdentifier =
            DeviceIdentifier(
                OuiTable.parse(ouiBytes),
                parseTsv(companiesTsv).mapNotNull { (k, v) -> k.toIntOrNull(16)?.let { it to v } }.toMap(),
                parseTsv(servicesTsv).toMap(),
                parseRules(rulesTsv),
                parseMeta(metaText),
            )
    }
}
