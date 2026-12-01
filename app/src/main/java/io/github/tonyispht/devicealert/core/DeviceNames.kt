package io.github.tonyispht.devicealert.core

/** A name the user gave a device: tied to one address, or to every device that advertises one exact name. */
data class DeviceName(val byAddress: Boolean, val key: String, val name: String)

/** The user's own device names. Address matches win over advertised-name matches. */
class DeviceNames(val entries: List<DeviceName> = emptyList()) {

    fun find(address: String, advertisedName: String?): DeviceName? {
        val mac = MacAddress.normalize(address)
        if (mac != null) entries.firstOrNull { it.byAddress && it.key == mac }?.let { return it }
        if (!advertisedName.isNullOrBlank()) {
            entries.firstOrNull { !it.byAddress && it.key.equals(advertisedName, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    /** Adds or replaces the name for this address or advertised name. A blank name removes it. */
    fun with(byAddress: Boolean, key: String, name: String): DeviceNames {
        val cleanKey = if (byAddress) MacAddress.normalize(key) ?: return this else key.trim().takeIf { it.isNotEmpty() } ?: return this
        val cleanName = clean(name)
        val rest = entries.filterNot { it.byAddress == byAddress && it.key.equals(cleanKey, ignoreCase = !byAddress) }
        return DeviceNames(if (cleanName.isEmpty()) rest else (rest + DeviceName(byAddress, cleanKey, cleanName)).takeLast(MAX_ENTRIES))
    }

    fun without(entry: DeviceName): DeviceNames = with(entry.byAddress, entry.key, "")

    fun serialize(): String = entries.joinToString("\n") { (if (it.byAddress) "A" else "N") + "\t" + clean(it.key) + "\t" + it.name }

    companion object {
        const val MAX_ENTRIES = 2_000
        const val MAX_NAME_LENGTH = 40

        /** Single line, no tabs, trimmed and limited in length. */
        fun clean(text: String): String = text.replace(Regex("[\\t\\r\\n]+"), " ").trim().take(MAX_NAME_LENGTH).trim()

        fun parse(text: String?): DeviceNames = DeviceNames(
            text.orEmpty().lineSequence().mapNotNull { line ->
                val p = line.split("\t", limit = 3)
                if (p.size < 3 || p[2].isBlank() || p[1].isBlank()) return@mapNotNull null
                when (p[0]) {
                    "A" -> MacAddress.normalize(p[1])?.let { DeviceName(true, it, p[2]) }
                    "N" -> DeviceName(false, p[1], p[2])
                    else -> null
                }
            }.take(MAX_ENTRIES).toList(),
        )
    }
}
