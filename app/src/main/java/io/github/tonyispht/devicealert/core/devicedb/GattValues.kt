package io.github.tonyispht.devicealert.core.devicedb

/** Turns the bytes of standard GATT characteristics into readable text. Pure, for the "Read details" feature. */
object GattValues {
    private val names = mapOf(
        "2a00" to "Device name", "2a01" to "Appearance", "2a04" to "Preferred connection", "2a07" to "TX power",
        "2a19" to "Battery level", "2a24" to "Model number", "2a25" to "Serial number", "2a26" to "Firmware revision",
        "2a27" to "Hardware revision", "2a28" to "Software revision", "2a29" to "Manufacturer",
        "2a6d" to "Pressure", "2a6e" to "Temperature", "2a6f" to "Humidity", "2a37" to "Heart rate",
        "2a1c" to "Temperature measurement", "2a1e" to "Intermediate temperature", "2a98" to "Weight",
    )
    private val textUuids = setOf("2a00", "2a24", "2a25", "2a26", "2a27", "2a28", "2a29")

    fun label(uuid16: String): String? = names[uuid16.lowercase()]

    fun describe(uuid16: String, b: ByteArray): String {
        val u = uuid16.lowercase()
        fun u8(i: Int) = b[i].toInt() and 0xFF
        fun u16(i: Int) = (u8(i + 1) shl 8) or u8(i)
        fun s16(i: Int) = u16(i).toShort().toInt()
        return when {
            b.isEmpty() -> "(empty)"
            u == "2a19" -> "${u8(0)} %"
            u == "2a6e" && b.size >= 2 -> "%.2f °C".format(s16(0) / 100.0)
            u == "2a6f" && b.size >= 2 -> "%.2f %%".format(u16(0) / 100.0)
            u == "2a6d" && b.size >= 4 -> "%.1f hPa".format((u16(0).toLong() or (u16(2).toLong() shl 16)) / 1000.0)
            u == "2a07" -> "${b[0].toInt()} dBm"
            u in textUuids || printable(b) -> String(b, Charsets.UTF_8).trim { it <= ' ' }
            else -> RawAdv.spaced(b.joinToString("") { "%02x".format(it) })
        }
    }

    private fun printable(b: ByteArray) = b.size >= 2 && b.all { val c = it.toInt() and 0xFF; c in 32..126 }
}
