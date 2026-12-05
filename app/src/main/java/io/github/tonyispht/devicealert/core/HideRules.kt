package io.github.tonyispht.devicealert.core

enum class HideKind(val label: String) {
    NAME("Name is"),
    NAME_PREFIX("Name starts with"),
    NAME_CONTAINS("Name contains"),
    TYPE("Type is"),
    /** [HideRule.value] is a [DeviceCategory] name. */
    CATEGORY("Category"),
}

/** Hide devices by name (exactly, by start, or by any part), by type (the device database's type text) or by category. */
data class HideRule(val kind: HideKind, val value: String) {
    /** Text for lists, such as `Name starts with "LG TV"` or `Category: Smart home`. */
    fun describe(): String = when (kind) {
        HideKind.CATEGORY -> "Category: " + (DeviceCategory.parse(value)?.label ?: value)
        else -> kind.label + " \"" + value + "\""
    }
}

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
        val category = DeviceCategory.of(type)?.name?.lowercase()
        return rules.any { r ->
            val v = key(r.value) ?: return@any false
            when (r.kind) {
                HideKind.NAME -> v in keys
                HideKind.NAME_PREFIX -> keys.any { it.startsWith(v) }
                HideKind.NAME_CONTAINS -> keys.any { it.contains(v) }
                HideKind.TYPE -> v == t
                HideKind.CATEGORY -> v == category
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
