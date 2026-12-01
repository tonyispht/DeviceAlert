package io.github.tonyispht.devicealert.core

import io.github.tonyispht.devicealert.core.devicedb.AdvertisementInfo
import io.github.tonyispht.devicealert.core.devicedb.Confidence
import io.github.tonyispht.devicealert.core.devicedb.FingerprintRule

/** One way a device could be recognized again: a rule kind and pattern, with a plain description for the person. */
data class RulePattern(val kind: String, val pattern: String, val description: String)

/** A rule the user taught the app: "devices that look like this are a [type] [model]". */
data class UserRule(val kind: String, val pattern: String, val type: String, val model: String) {
    fun toFingerprint() = FingerprintRule(kind, pattern, type, model.ifBlank { "-" }, Confidence.KNOWN)
}

/** Building and storing the rules the user teaches the app. Pure text handling, stored as one line per rule. */
object UserRules {
    private val GENERIC_SERVICES = setOf("1800", "1801", "180a", "180f", "1805", "1804")
    const val MAX_RULES = 200
    const val MAX_TEXT = 40

    /** The stable clues in an advertisement that could identify more devices of the same kind, best first. */
    fun patternsFor(ad: AdvertisementInfo): List<RulePattern> {
        val out = ArrayList<RulePattern>()
        ad.name?.trim()?.let { name ->
            val token = name.split(Regex("[_\\- ]+")).firstOrNull { it.length >= 4 }?.lowercase()
            if (token != null && !token.matches(Regex("[0-9a-f]{12}")) && !token.matches(Regex("[0-9a-f:]{17}"))) {
                out += RulePattern("name", token, "Name contains \"$token\"")
            }
        }
        val services = ad.serviceUuids.map { it.lowercase() }.filter { it !in GENERIC_SERVICES }.distinct()
        if (services.size >= 2) out += RulePattern("combo", services.take(3).joinToString("+"), "Offers services " + services.take(3).joinToString(" + "))
        services.take(2).forEach { out += RulePattern("service", it, "Offers service $it") }
        for ((id, data) in ad.manufacturerHex) {
            val idHex = "%04x".format(id)
            val clean = data.filter { it.isLetterOrDigit() }.lowercase()
            if (clean.length >= 4) out += RulePattern("company_data", "$idHex:${clean.take(4)}", "Company $idHex data starts ${clean.take(4)}")
            else out += RulePattern("company", idHex, "Company id $idHex")
        }
        return out.distinctBy { it.kind + it.pattern }
    }

    fun clean(text: String): String = text.filter { !it.isISOControl() }.trim().take(MAX_TEXT)

    fun serialize(rules: List<UserRule>): String =
        rules.joinToString("\n") { listOf(it.kind, it.pattern, it.type, it.model).joinToString("\t") }

    fun parse(text: String?): List<UserRule> = text.orEmpty().lineSequence().mapNotNull { line ->
        val p = line.split("\t")
        if (p.size < 4 || p[0] !in setOf("name", "service", "combo", "company", "company_data") || p[1].isBlank() || p[2].isBlank()) null
        else UserRule(p[0], p[1], clean(p[2]), clean(p[3]))
    }.take(MAX_RULES).toList()

    /** Adds [rule] in front, replacing an older rule for the same clue. */
    fun add(rules: List<UserRule>, rule: UserRule): List<UserRule> =
        (listOf(rule) + rules.filterNot { it.kind == rule.kind && it.pattern == rule.pattern }).take(MAX_RULES)
}
