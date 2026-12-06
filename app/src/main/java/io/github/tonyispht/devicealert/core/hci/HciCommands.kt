package io.github.tonyispht.devicealert.core.hci

import io.github.tonyispht.devicealert.core.ScanModeSetting

/** HCI command opcodes, each (OGF shl 10) or OCF. */
object HciOpcode {
    const val RESET = 0x0C03
    const val SET_EVENT_MASK = 0x0C01
    const val READ_LOCAL_VERSION = 0x1001
    const val READ_LOCAL_FEATURES = 0x1003
    const val LE_SET_EVENT_MASK = 0x2001
    const val LE_SET_SCAN_PARAMETERS = 0x200B
    const val LE_SET_SCAN_ENABLE = 0x200C
    const val LE_SET_EXT_SCAN_PARAMETERS = 0x2041
    const val LE_SET_EXT_SCAN_ENABLE = 0x2042
}

/** Scan PHY bits for the extended scan commands. */
object HciPhy {
    const val LE_1M = 0x01
    const val LE_CODED = 0x04
}

/** How an external adapter should scan. [interval] and [window] are in units of 0.625 ms, as HCI wants them. */
data class HciScanConfig(
    /** Active scanning asks advertisers for their scan response, which is where many devices keep their name. */
    val activeScan: Boolean = true,
    val interval: Int,
    val window: Int,
    /** Off, so every packet arrives and a device's signal strength and presence stay current. */
    val filterDuplicates: Boolean = false,
) {
    companion object {
        /** Same three choices as the phone's own scanner. An external adapter has no hardware filter to save power. */
        fun forMode(mode: ScanModeSetting): HciScanConfig = when (mode) {
            ScanModeSetting.LOW_LATENCY -> HciScanConfig(interval = 0x0030, window = 0x0030) // 30 ms every 30 ms
            ScanModeSetting.BALANCED -> HciScanConfig(interval = 0x0060, window = 0x0030) // 30 ms every 60 ms
            ScanModeSetting.LOW_POWER -> HciScanConfig(interval = 0x0C80, window = 0x0200) // 320 ms every 2 s
        }
    }
}

/** Builds HCI command packets: opcode (2 bytes, little endian), parameter length, parameters. */
object HciCommands {

    fun build(opcode: Int, params: ByteArray = ByteArray(0)): ByteArray {
        require(params.size <= 255) { "HCI parameters are at most 255 bytes" }
        val out = ByteArray(3 + params.size)
        out[0] = (opcode and 0xFF).toByte()
        out[1] = ((opcode shr 8) and 0xFF).toByte()
        out[2] = params.size.toByte()
        params.copyInto(out, 3)
        return out
    }

    fun reset(): ByteArray = build(HciOpcode.RESET)

    fun readLocalVersion(): ByteArray = build(HciOpcode.READ_LOCAL_VERSION)

    fun readLocalFeatures(): ByteArray = build(HciOpcode.READ_LOCAL_FEATURES)

    /** Realtek vendor command: the chip's ROM revision, which decides which firmware patch it needs. */
    fun readRealtekRomVersion(): ByteArray = build(RealtekFirmware.OP_READ_ROM_VERSION)

    /** Realtek vendor command: one piece of firmware (see [RealtekFirmware.pieces]). */
    fun realtekDownload(piece: ByteArray): ByteArray = build(RealtekFirmware.OP_DOWNLOAD, piece)

    /** The default event mask plus the LE Meta event (bit 61), which carries the advertising reports. */
    fun setEventMask(): ByteArray =
        build(HciOpcode.SET_EVENT_MASK, bytes(0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0x1F, 0x00, 0x20))

    /** LE events wanted: advertising report (bit 1), directed advertising report (bit 10), extended advertising report (bit 12). */
    fun leSetEventMask(): ByteArray =
        build(HciOpcode.LE_SET_EVENT_MASK, bytes(0x02, 0x14, 0, 0, 0, 0, 0, 0))

    fun leSetScanParameters(config: HciScanConfig): ByteArray = build(
        HciOpcode.LE_SET_SCAN_PARAMETERS,
        bytes(
            if (config.activeScan) 1 else 0,
            config.interval and 0xFF, (config.interval shr 8) and 0xFF,
            config.window and 0xFF, (config.window shr 8) and 0xFF,
            0x00, // own address type: public
            0x00, // accept every advertiser
        ),
    )

    fun leSetScanEnable(enable: Boolean, filterDuplicates: Boolean): ByteArray =
        build(HciOpcode.LE_SET_SCAN_ENABLE, bytes(if (enable) 1 else 0, if (filterDuplicates) 1 else 0))

    /** [phys] is a mix of [HciPhy] bits; each chosen PHY gets the same scan type, interval and window. */
    fun leSetExtScanParameters(config: HciScanConfig, phys: Int): ByteArray {
        val values = ArrayList<Int>()
        values.add(0x00) // own address type: public
        values.add(0x00) // accept every advertiser
        values.add(phys)
        for (bit in intArrayOf(HciPhy.LE_1M, HciPhy.LE_CODED)) {
            if ((phys and bit) != 0) {
                values.add(if (config.activeScan) 1 else 0)
                values.add(config.interval and 0xFF)
                values.add((config.interval shr 8) and 0xFF)
                values.add(config.window and 0xFF)
                values.add((config.window shr 8) and 0xFF)
            }
        }
        return build(HciOpcode.LE_SET_EXT_SCAN_PARAMETERS, bytes(*values.toIntArray()))
    }

    /** Duration 0 and period 0 mean scan until told to stop. */
    fun leSetExtScanEnable(enable: Boolean, filterDuplicates: Boolean): ByteArray =
        build(HciOpcode.LE_SET_EXT_SCAN_ENABLE, bytes(if (enable) 1 else 0, if (filterDuplicates) 1 else 0, 0, 0, 0, 0))

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
}

/** Plain-words names for HCI status codes shown in Diagnostics. */
object HciStatus {
    fun text(status: Int): String = when (status) {
        0x00 -> "success"
        0x01 -> "unknown command"
        0x0C -> "command disallowed"
        0x11 -> "unsupported feature or value"
        0x12 -> "invalid parameters"
        else -> "error 0x%02X".format(status)
    }
}
