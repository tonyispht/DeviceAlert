package io.github.tonyispht.devicealert.core

/** MAC address parsing and normalization. */
object MacAddress {
    private val colonForm = Regex("^[0-9A-Fa-f]{2}(:[0-9A-Fa-f]{2}){5}$")
    private val dashForm = Regex("^[0-9A-Fa-f]{2}(-[0-9A-Fa-f]{2}){5}$")
    private val bareForm = Regex("^[0-9A-Fa-f]{12}$")

    /**
     * Returns the address as uppercase hex pairs separated by colons (for example `AA:BB:CC:DD:EE:FF`),
     * or null if [input] is not a valid MAC address. Accepts colon, dash or no separators. Surrounding
     * whitespace is ignored.
     */
    fun normalize(input: String): String? {
        val trimmed = input.trim()
        val hex = when {
            colonForm.matches(trimmed) -> trimmed.replace(":", "")
            dashForm.matches(trimmed) -> trimmed.replace("-", "")
            bareForm.matches(trimmed) -> trimmed
            else -> return null
        }
        return hex.uppercase().chunked(2).joinToString(":")
    }

    fun isValid(input: String): Boolean = normalize(input) != null

    private val prefixSeparated = Regex("^[0-9A-Fa-f]{2}([:-][0-9A-Fa-f]{2}){1,4}$")
    private val prefixBare = Regex("^([0-9A-Fa-f]{2}){2,5}$")

    /**
     * Returns an address prefix of two to five bytes as uppercase colon-separated pairs (`CC:61:E5`), or null.
     * Accepts colon or dash separators, with an optional trailing separator or `*` (`CC:61:E5:`, `CC:61:E5:*`).
     * Bare hex such as `CC61E5` counts only with a trailing `*`, so ordinary names made of hex letters are not
     * mistaken for prefixes. A full six-byte address is not a prefix.
     */
    fun normalizePrefix(input: String): String? {
        var text = input.trim()
        val wildcard = text.endsWith("*")
        if (wildcard) text = text.dropLast(1)
        text = text.trimEnd(':', '-')
        val ok = prefixSeparated.matches(text) || (wildcard && prefixBare.matches(text))
        if (!ok) return null
        return text.replace(":", "").replace("-", "").uppercase().chunked(2).joinToString(":")
    }

    /** True when [address] (any MAC form) begins with the normalized [prefix]. */
    fun hasPrefix(address: String, prefix: String): Boolean {
        val full = normalize(address) ?: return false
        return full.startsWith("$prefix:")
    }
}
