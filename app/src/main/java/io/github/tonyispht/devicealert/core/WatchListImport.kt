package io.github.tonyispht.devicealert.core

/** Outcome of reading a pasted or loaded device list. Nothing is stored until the caller saves [entries]. */
data class ImportResult(
    val entries: List<WatchEntry>,
    /** Lines skipped because the device is already on the list or appears earlier in the import. */
    val duplicates: Int,
    /** Lines that could not be used, as (1-based line number, reason). The text of the line is not kept. */
    val invalid: List<Pair<Int, ValidationError>>,
)

/**
 * Reads one device per line. A line is a MAC address (colon, dash or bare hex), an address prefix of two to
 * five bytes (`CC:61:E5`, `CC:61:E5:*`) or a device name.
 * `Label, value` sets the label, where value is a MAC or a name. Blank lines and lines starting with `#` are
 * ignored. Names are matched exactly (case-sensitive), the same default as adding a device by hand; MAC
 * entries and names use the default cooldown.
 */
object WatchListImport {

    fun parse(text: String, existing: List<WatchEntry>): ImportResult {
        val accepted = mutableListOf<WatchEntry>()
        val invalid = mutableListOf<Pair<Int, ValidationError>>()
        var duplicates = 0

        text.lines().forEachIndexed { index, raw ->
            val line = raw.trim().trimStart(BYTE_ORDER_MARK)
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed

            if (line.startsWith("rule |", ignoreCase = true)) {
                val parts = line.split("|").map { it.trim() }
                val value = parts.getOrNull(2).orEmpty()
                val draft = WatchEntryDraft(label = parts.getOrNull(1).orEmpty().ifEmpty { value }, matchType = MatchType.DEVICE_RULE, matchValue = value)
                val pending = accepted.mapIndexed { i, e -> e.copy(id = -(i + 1).toLong()) }
                val result = WatchEntryValidator.validate(draft, existing + pending)
                when {
                    result.entry != null -> accepted += result.entry
                    ValidationError.RULE_DUPLICATE in result.errors -> duplicates++
                    else -> invalid += (index + 1) to result.errors.first()
                }
                return@forEachIndexed
            }
            val (label, value) = split(line)
            val type = when {
                MacAddress.isValid(value) -> MatchType.MAC
                MacAddress.normalizePrefix(value) != null -> MatchType.MAC_PREFIX
                else -> MatchType.NAME
            }
            val draft = WatchEntryDraft(
                label = label ?: when (type) {
                    MatchType.MAC -> MacAddress.normalize(value)!!
                    MatchType.MAC_PREFIX -> MacAddress.normalizePrefix(value)!! + ":*"
                    MatchType.NAME, MatchType.DEVICE_RULE -> value
                },
                matchType = type,
                matchValue = value,
            )
            // Entries accepted earlier have id 0, which the validator ignores as "the entry being edited", so give
            // them temporary distinct ids for the duplicate check only.
            val pending = accepted.mapIndexed { i, e -> e.copy(id = -(i + 1).toLong()) }
            val result = WatchEntryValidator.validate(draft, existing + pending)
            val entry = result.entry
            when {
                entry != null -> accepted += entry
                ValidationError.MAC_DUPLICATE in result.errors || ValidationError.NAME_DUPLICATE in result.errors ||
                    ValidationError.PREFIX_DUPLICATE in result.errors -> duplicates++
                else -> invalid += (index + 1) to result.errors.first()
            }
        }
        return ImportResult(accepted, duplicates, invalid)
    }

    /** Splits `Label, value` when the part after the last comma is a MAC or address prefix; otherwise the whole line is the value. */
    private fun split(line: String): Pair<String?, String> {
        val comma = line.lastIndexOf(',')
        if (comma > 0) {
            val tail = line.substring(comma + 1).trim()
            val head = line.substring(0, comma).trim()
            if (head.isNotEmpty() && (MacAddress.isValid(tail) || MacAddress.normalizePrefix(tail) != null)) return head to tail
        }
        return null to line
    }

    private val BYTE_ORDER_MARK = Char(0xFEFF)
}
