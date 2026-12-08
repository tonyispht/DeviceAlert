package io.github.tonyispht.devicealert.core.safety

/**
 * The non-owner "play a sound" commands of the Apple/Google unwanted-tracker draft (IETF DULT accessory protocol).
 * Values are little-endian. A tag only obeys while it is separated from its owner.
 */
object DultProtocol {
    const val SERVICE = "15190001-12f4-c226-88ed-2ac5579f2a85"
    const val CHARACTERISTIC = "8e0c0001-1d68-fb92-bf61-48377421680e"
    const val SOUND_START = 0x0300
    const val SOUND_STOP = 0x0301
    const val COMMAND_RESPONSE = 0x0302
    const val SOUND_COMPLETED = 0x0303
    const val STATUS_SUCCESS = 0x0000

    fun command(opcode: Int): ByteArray = byteArrayOf((opcode and 0xFF).toByte(), (opcode shr 8).toByte())

    private fun u16(b: ByteArray, at: Int) = (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)

    /** The status the tag answered for [command], or null when [value] is not that answer. */
    fun responseStatus(value: ByteArray, command: Int): Int? =
        if (value.size >= 6 && u16(value, 0) == COMMAND_RESPONSE && u16(value, 2) == command) u16(value, 4) else null
}
