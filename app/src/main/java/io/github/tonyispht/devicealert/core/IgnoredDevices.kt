package io.github.tonyispht.devicealert.core

data class IgnoredDevice(val address: String, val label: String)

/** Devices the user marked "this is mine": they never raise the tracker alert or the TRACKING? badge. */
class IgnoredDevices(val entries: List<IgnoredDevice> = emptyList()) {
    fun contains(address: String): Boolean {
        val mac = MacAddress.normalize(address) ?: return false
        return entries.any { it.address == mac }
    }

    fun with(address: String, label: String): IgnoredDevices {
        val mac = MacAddress.normalize(address) ?: return this
        val rest = entries.filterNot { it.address == mac }
        return IgnoredDevices((rest + IgnoredDevice(mac, DeviceNames.clean(label))).takeLast(MAX_ENTRIES))
    }

    fun without(address: String): IgnoredDevices {
        val mac = MacAddress.normalize(address) ?: return this
        return IgnoredDevices(entries.filterNot { it.address == mac })
    }

    fun serialize(): String = entries.joinToString("\n") { "I\t${it.address}\t${it.label}" }

    companion object {
        const val MAX_ENTRIES = 500

        fun parse(text: String?): IgnoredDevices = IgnoredDevices(
            text.orEmpty().lineSequence().mapNotNull { line ->
                val p = line.split("\t", limit = 3)
                if (p.size < 2 || p[0] != "I") return@mapNotNull null
                MacAddress.normalize(p[1])?.let { IgnoredDevice(it, p.getOrElse(2) { "" }) }
            }.take(MAX_ENTRIES).toList(),
        )
    }
}
