package io.github.tonyispht.devicealert.core.signal

/** One length-type-value record from a Bluetooth advertisement. */
data class AdRecord(val type: Int, val data: ByteArray) {
    val typeName: String get() = AdvRecords.typeName(type)
    val hex: String get() = data.joinToString("") { "%02x".format(it) }
}

/** How a byte position behaves across several packets from the same device. */
enum class ByteBehavior(val label: String) { STATIC("static"), COUNTER("counter"), STATE("state"), VARYING("varying") }

object AdvRecords {
    /** Splits a raw advertisement (hex) into records. Stops at a zero length or a record that overruns the data. */
    fun parse(rawHex: String?): List<AdRecord> {
        val bytes = hexToBytes(rawHex) ?: return emptyList()
        val out = ArrayList<AdRecord>()
        var i = 0
        while (i < bytes.size) {
            val len = bytes[i].toInt() and 0xFF
            if (len == 0 || i + 1 + len > bytes.size) break
            val type = bytes[i + 1].toInt() and 0xFF
            out += AdRecord(type, bytes.copyOfRange(i + 2, i + 1 + len))
            i += 1 + len
        }
        return out
    }

    fun hexToBytes(hex: String?): ByteArray? {
        if (hex.isNullOrBlank()) return null
        val clean = hex.filter { it.isLetterOrDigit() }
        if (clean.length % 2 != 0) return null
        return try {
            ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        } catch (_: NumberFormatException) {
            null
        }
    }

    fun typeName(type: Int): String = when (type) {
        0x01 -> "Flags"
        0x02, 0x03 -> "Services 16-bit"
        0x04, 0x05 -> "Services 32-bit"
        0x06, 0x07 -> "Services 128-bit"
        0x08 -> "Short name"
        0x09 -> "Name"
        0x0A -> "Tx power"
        0x14, 0x15 -> "Service solicitation"
        0x16 -> "Service data 16"
        0x19 -> "Appearance"
        0x20 -> "Service data 32"
        0x21 -> "Service data 128"
        0x2B -> "LE supported features"
        0xFF -> "Manufacturer data"
        else -> "Type 0x%02X".format(type)
    }

    /**
     * Classifies each byte position by how it changed across [packets] (hex strings of equal use, oldest first).
     * Needs at least 3 packets of the same length; otherwise returns an empty list.
     * static: never changes. counter: steps by 1, or wraps. state: only a few distinct values. varying: anything else.
     */
    fun byteBehavior(packets: List<String>): List<ByteBehavior> {
        val rows = packets.mapNotNull { hexToBytes(it) }
        if (rows.size < 3) return emptyList()
        val length = rows.last().size
        val same = rows.filter { it.size == length }
        if (same.size < 3) return emptyList()
        return (0 until length).map { pos ->
            val values = same.map { it[pos].toInt() and 0xFF }
            val distinct = values.toSet().size
            when {
                distinct == 1 -> ByteBehavior.STATIC
                isCounter(values) -> ByteBehavior.COUNTER
                distinct <= 3 -> ByteBehavior.STATE
                else -> ByteBehavior.VARYING
            }
        }
    }

    private fun isCounter(values: List<Int>): Boolean {
        var steps = 0
        var ones = 0
        for (k in 1 until values.size) {
            val d = (values[k] - values[k - 1]) and 0xFF
            if (d != 0) {
                steps++
                if (d == 1) ones++
            }
        }
        return steps >= 2 && ones * 10 >= steps * 7
    }
}
