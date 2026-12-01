package io.github.tonyispht.devicealert.core.devicedb

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Arrays

/**
 * Vendor lookup by Bluetooth/MAC address from the bundled IEEE registry (oui.bin, see tools/build_devicedb.py).
 * The longest assignment wins: 36-bit (MA-S), then 28-bit (MA-M), then 24-bit (MA-L).
 */
class OuiTable private constructor(
    private val offsets: IntArray,
    private val blob: ByteArray,
    private val keys24: LongArray,
    private val names24: IntArray,
    private val keys28: LongArray,
    private val names28: IntArray,
    private val keys36: LongArray,
    private val names36: IntArray,
) {
    val sizes: Triple<Int, Int, Int> get() = Triple(keys24.size, keys28.size, keys36.size)

    /** [mac] is the 48-bit address as a number. Returns the registered vendor or null. */
    fun lookup(mac: Long): String? {
        find(keys36, names36, mac ushr 12)?.let { return it }
        find(keys28, names28, mac ushr 20)?.let { return it }
        return find(keys24, names24, mac ushr 24)
    }

    private fun find(keys: LongArray, names: IntArray, key: Long): String? {
        val i = Arrays.binarySearch(keys, key)
        if (i < 0) return null
        val n = names[i]
        return String(blob, offsets[n], offsets[n + 1] - offsets[n], Charsets.UTF_8)
    }

    companion object {
        fun parse(bytes: ByteArray): OuiTable {
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            val magic = ByteArray(4).also { b.get(it) }
            require(String(magic) == "DOUI") { "Not a device database file" }
            require(b.getInt() == 1) { "Unsupported device database version" }
            val nameCount = b.getInt()
            val offsets = IntArray(nameCount + 1) { b.getInt() }
            val blob = ByteArray(offsets[nameCount]).also { b.get(it) }
            fun table(): Pair<LongArray, IntArray> {
                val count = b.getInt()
                val keys = LongArray(count) { b.getLong() }
                val names = IntArray(count) { b.getInt() }
                return keys to names
            }
            val (k24, n24) = table()
            val (k28, n28) = table()
            val (k36, n36) = table()
            return OuiTable(offsets, blob, k24, n24, k28, n28, k36, n36)
        }
    }
}
