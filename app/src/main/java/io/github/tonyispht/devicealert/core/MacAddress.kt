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
}
