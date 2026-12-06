package io.github.tonyispht.devicealert.core.hci

/** Reads a bundled firmware file by its path under the app's assets. Null when there is no such file. */
fun interface FirmwareSource {
    fun read(path: String): ByteArray?
}

/** A Realtek controller family that starts up without its firmware and can be patched over HCI. */
class RealtekChip(val name: String, val firmwarePath: String, val configPath: String?)

/**
 * Loading firmware into a Realtek Bluetooth adapter. Many of them (the TP-Link UB500 among them) start in a ROM state
 * that answers setup commands but does not deliver scan results until a patch is sent to it. The patch is not stored
 * on the adapter, so it is sent every time the adapter is plugged in.
 *
 * The firmware file holds one patch per chip ROM revision; the patch for this adapter's revision is cut out, its
 * last four bytes are replaced by the file's version number, the small config file is appended, and the result is
 * sent in pieces with the vendor "download" command.
 */
object RealtekFirmware {
    const val MANUFACTURER_ID = 0x005D

    /** HCI vendor commands: download one piece of firmware, and read the chip's ROM revision. */
    const val OP_DOWNLOAD = 0xFC20
    const val OP_READ_ROM_VERSION = 0xFC6D

    /** The LMP subversion an RTL8761 reports while it is still in its ROM state (after a patch it reports another). */
    const val ROM_LMP_8761 = 0x8761
    private const val HCI_REVISION_8761B = 0x000B

    private const val PIECE_BYTES = 252
    private const val SIGNATURE = "Realtech"
    private const val HEADER_BYTES = 14
    private const val MAX_PATCHES = 64

    val RTL8761BU = RealtekChip("RTL8761BU", "rtl_bt/rtl8761bu_fw.bin", "rtl_bt/rtl8761bu_config.bin")

    /** The chip family whose firmware the app carries, when this controller is one that still needs it. */
    fun chipNeedingFirmware(manufacturerId: Int, lmpSubversion: Int, hciRevision: Int): RealtekChip? =
        if (manufacturerId == MANUFACTURER_ID && lmpSubversion == ROM_LMP_8761 && hciRevision == HCI_REVISION_8761B) RTL8761BU else null

    /** A Realtek RTL8761 still in ROM state, but of a revision the app has no firmware for. */
    fun isRomWithoutFirmware(manufacturerId: Int, lmpSubversion: Int, hciRevision: Int): Boolean =
        manufacturerId == MANUFACTURER_ID && lmpSubversion == ROM_LMP_8761 && hciRevision != HCI_REVISION_8761B

    sealed interface Image {
        class Ok(val bytes: ByteArray, val firmwareVersion: Long) : Image
        class Bad(val reason: String) : Image
    }

    /** Builds what has to be sent to a chip whose ROM revision is [romVersion]: its patch plus the config file. */
    fun buildImage(firmware: ByteArray, config: ByteArray?, romVersion: Int): Image {
        if (firmware.size < HEADER_BYTES) return Image.Bad("the firmware file is too short")
        if (String(firmware, 0, SIGNATURE.length, Charsets.ISO_8859_1) != SIGNATURE) {
            return Image.Bad("the firmware file is in a format this app does not read")
        }
        val version = u32(firmware, 8)
        val count = u16(firmware, 12)
        if (count == 0 || count > MAX_PATCHES) return Image.Bad("the firmware file lists $count patches")
        val chipIdsAt = HEADER_BYTES
        val lengthsAt = chipIdsAt + 2 * count
        val offsetsAt = lengthsAt + 2 * count
        if (offsetsAt + 4 * count > firmware.size) return Image.Bad("the firmware file is cut off")

        val wanted = romVersion + 1
        var index = -1
        for (i in 0 until count) {
            if (u16(firmware, chipIdsAt + 2 * i) == wanted) {
                index = i
                break
            }
        }
        if (index < 0) return Image.Bad("the firmware file has no patch for chip revision $romVersion")

        val length = u16(firmware, lengthsAt + 2 * index)
        val offset = u32(firmware, offsetsAt + 4 * index)
        if (length < 4 || offset + length > firmware.size) return Image.Bad("the patch lies outside the firmware file")

        val extra = config ?: ByteArray(0)
        val out = ByteArray(length + extra.size)
        firmware.copyInto(out, 0, offset.toInt(), offset.toInt() + length)
        for (k in 0 until 4) out[length - 4 + k] = ((version shr (8 * k)) and 0xFF).toByte()
        extra.copyInto(out, length)
        return Image.Ok(out, version)
    }

    /**
     * The parameters of each download command: one index byte, then up to 252 bytes of the image. The index counts
     * up from 0 and wraps past 0x7F to 1; the last piece has bit 7 set so the chip knows it is complete.
     */
    fun pieces(image: ByteArray): List<ByteArray> {
        val count = image.size / PIECE_BYTES + 1
        return List(count) { i ->
            var index = if (i > 0x7F) (i and 0x7F) + 1 else i
            val last = i == count - 1
            val length = if (last) image.size % PIECE_BYTES else PIECE_BYTES
            if (last) index = index or 0x80
            val piece = ByteArray(1 + length)
            piece[0] = index.toByte()
            image.copyInto(piece, 1, i * PIECE_BYTES, i * PIECE_BYTES + length)
            piece
        }
    }

    private fun u16(b: ByteArray, o: Int): Int = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun u32(b: ByteArray, o: Int): Long =
        (u16(b, o).toLong()) or (u16(b, o + 2).toLong() shl 16)
}
