package io.github.tonyispht.devicealert.core

enum class HideKind { NAME, TYPE }

/** Hide every device with this name, or every device of this type (the device database's type text). */
data class HideRule(val kind: HideKind, val value: String)

/**
 * Rules that leave devices out of the scanner list and the new-device sound, like hiding one address but for a
 * whole group. Names and types compare without regard to case or surrounding spaces. The device collection is
 * not affected.
 */
class HideRules(val rules: List<HideRule> = emptyList()) {

    fun isEmpty() = rules.isEmpty()

    /** True when a device called any of [names] (advertised or given by you), or of [type], is hidden. */
    fun hides(names: List<String?>, type: String?): Boolean {
        if (rules.isEmpty()) return false
        val keys = names.mapNotNull { key(it) }
        val t = key(type)
        return rules.any { r ->
            val v = key(r.value)
            when (r.kind) {
                HideKind.NAME -> v != null && v in keys
                HideKind.TYPE -> v != null && v == t
            }
        }
    }

    fun with(rule: HideRule): HideRules {
        val clean = DeviceNames.clean(rule.value).trim()
        if (clean.isEmpty()) return this
        val r = HideRule(rule.kind, clean)
        val rest = rules.filterNot { it.kind == r.kind && key(it.value) == key(r.value) }
        return HideRules((rest + r).takeLast(MAX_RULES))
    }

    fun without(rule: HideRule): HideRules =
        HideRules(rules.filterNot { it.kind == rule.kind && key(it.value) == key(rule.value) })

    fun serialize(): String = rules.joinToString("\n") { "R\t${it.kind.name}\t${it.value}" }

    companion object {
        const val MAX_RULES = 200

        private fun key(s: String?): String? = s?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

        fun parse(text: String?): HideRules = HideRules(
            text.orEmpty().lineSequence().mapNotNull { line ->
                val p = line.split("\t", limit = 3)
                if (p.size < 3 || p[0] != "R") return@mapNotNull null
                val kind = runCatching { HideKind.valueOf(p[1]) }.getOrNull() ?: return@mapNotNull null
                p[2].trim().takeIf { it.isNotEmpty() }?.let { HideRule(kind, it) }
            }.take(MAX_RULES).toList(),
        )
    }
}
