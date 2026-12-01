package io.github.tonyispht.devicealert.core.devicedb

/** Everything an advertisement carried, as text for the Raw data view and its copy button. */
object RawAdv {
    fun text(
        name: String?,
        manufacturerHex: Map<Int, String>,
        serviceUuids: List<String>,
        serviceDataHex: Map<String, String>,
        txPower: Int?,
        flags: Int?,
        rawHex: String?,
        companyName: (Int) -> String? = { null },
    ): String {
        val lines = ArrayList<String>()
        lines += "Name: ${name ?: "(none advertised)"}"
        flags?.let { lines += "Flags: 0x%02x".format(it) }
        txPower?.let { lines += "TX power: $it dBm" }
        if (serviceUuids.isNotEmpty()) lines += "Services: " + serviceUuids.joinToString(", ")
        for ((id, hex) in manufacturerHex.toSortedMap()) {
            lines += "Manufacturer %04x${companyName(id)?.let { " ($it)" } ?: ""}:".format(id)
            lines += "  " + spaced(hex)
        }
        for ((uuid, hex) in serviceDataHex) {
            lines += "Service data $uuid:"
            lines += "  " + spaced(hex)
        }
        if (!rawHex.isNullOrEmpty()) {
            lines += "Full advert (${rawHex.length / 2} bytes):"
            lines += "  " + spaced(rawHex)
        }
        return lines.joinToString("\n")
    }

    fun spaced(hex: String): String = hex.chunked(2).joinToString(" ")
}
