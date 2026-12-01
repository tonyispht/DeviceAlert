package io.github.tonyispht.devicealert.core.devicedb

import io.github.tonyispht.devicealert.core.MacAddress

/** What a scan result tells us. Manufacturer data is hex without spaces, keyed by Bluetooth company id. */
data class AdvertisementInfo(
    val address: String,
    val name: String?,
    val manufacturerHex: Map<Int, String> = emptyMap(),
    val serviceUuids: List<String> = emptyList(),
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

class FingerprintRule(val kind: String, val pattern: String, val type: String, val model: String, val confidence: Confidence)

/** Combines the vendor registry, Bluetooth SIG numbers and the hand-written rules. All lookups are offline. */
class DeviceIdentifier(
    private val oui: OuiTable,
    private val companies: Map<Int, String>,
    private val services: Map<String, String>,
    rules: List<FingerprintRule>,
    val meta: Map<String, String> = emptyMap(),
) {
    private val companyData = rules.filter { it.kind == "company_data" }
    private val companyRules = rules.filter { it.kind == "company" }.associateBy { it.pattern.lowercase() }
    private val serviceRules = rules.filter { it.kind == "service" }.associateBy { it.pattern.lowercase() }
    private val ouiRules = rules.filter { it.kind == "oui" }
    private val vendorRules = rules.filter { it.kind == "vendor" }
    private val nameRules = rules.filter { it.kind == "name" }

    private val cache = object : LinkedHashMap<AdvertisementInfo, DeviceIdentity>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<AdvertisementInfo, DeviceIdentity>?) = size > 512
    }

    @Synchronized
    fun identify(ad: AdvertisementInfo): DeviceIdentity = cache.getOrPut(ad) { FindMy.refine(compute(ad), ad.manufacturerHex) }

    fun serviceName(uuid: String): String? = services[uuid.lowercase()]

    fun companyName(id: Int): String? = companies[id]

    private fun compute(ad: AdvertisementInfo): DeviceIdentity {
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
