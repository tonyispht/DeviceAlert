package io.github.tonyispht.devicealert.core.hci

import io.github.tonyispht.devicealert.core.Clock

/** A byte pipe to a Bluetooth controller. The USB version lives in the scan package; tests use a fake. */
interface HciTransport {
    /** Sends one HCI command packet. Returns false if it could not be sent. */
    fun sendCommand(packet: ByteArray): Boolean

    /** Waits up to [timeoutMillis] for bytes from the controller. Null means nothing arrived. Throws java.io.IOException when the link is gone. */
    fun read(timeoutMillis: Int): ByteArray?
}

class ControllerInfo(
    val hciVersion: Int,
    val manufacturerId: Int,
    val lmpSubversion: Int,
    val leSupported: Boolean?,
    val hciRevision: Int = 0,
    /** Set when the app sent firmware to the adapter during setup. */
    val firmwareNote: String? = null,
) {
    fun describe(): String = "Bluetooth ${versionName(hciVersion)}, ${manufacturerName(manufacturerId)}"

    /** The raw version numbers, for Diagnostics: they show whether an adapter is in a ROM state or running firmware. */
    fun technical(): String =
        "HCI %d rev 0x%04X, LMP 0x%04X".format(hciVersion, hciRevision, lmpSubversion) + (firmwareNote?.let { ", $it" } ?: "")

    companion object {
        fun versionName(hciVersion: Int): String = when (hciVersion) {
            6 -> "4.0"
            7 -> "4.1"
            8 -> "4.2"
            9 -> "5.0"
            10 -> "5.1"
            11 -> "5.2"
            12 -> "5.3"
            13 -> "5.4"
            14 -> "6.0"
            else -> "(HCI $hciVersion)"
        }

        fun manufacturerName(id: Int): String = when (id) {
            0x0002 -> "Intel"
            0x000A -> "CSR"
            0x000D -> "Texas Instruments"
            0x000F -> "Broadcom"
            0x001D -> "Qualcomm"
            0x0046 -> "MediaTek"
            0x0059 -> "Nordic"
            0x005D -> "Realtek"
            else -> "maker 0x%04X".format(id)
        }
    }
}

sealed interface SessionStart {
    class Ready(val info: ControllerInfo, val extended: Boolean) : SessionStart
    class Failed(val reason: String) : SessionStart
}

/**
 * Talks HCI to a Bluetooth controller to scan for LE advertisements. Blocking: call from a background thread.
 * One command at a time; events that arrive while waiting for an answer are not lost.
 */
class HciScanSession(
    private val transport: HciTransport,
    private val clock: Clock,
    /** Firmware files for adapters that start without any (Realtek). Null: none can be loaded. */
    private val firmware: FirmwareSource? = null,
    private val reportSink: (AdvReport) -> Unit,
) {
    /** How many HCI events the adapter has sent, and how many advertising reports were in them (before merging). */
    @Volatile
    var eventCount = 0L
        private set

    @Volatile
    var reportCount = 0L
        private set

    private val framer = HciEventFramer()
    private var scanningExtended = false
    private var scanningOn = false

    /** Pieces of extended advertisements that arrive in several reports, by address and set id. */
    private val fragments = HashMap<String, ByteArray>()

    private class Reply(val kind: Kind, val status: Int, val returnParams: ByteArray) {
        enum class Kind { ANSWERED, TIMEOUT, NOT_SENT }

        val ok: Boolean get() = kind == Kind.ANSWERED && status == 0
    }

    private class Base(val info: ControllerInfo?, val error: String?)

    private class Version(val hciVersion: Int, val hciRevision: Int, val manufacturer: Int, val lmpSubversion: Int)

    fun start(config: HciScanConfig, shouldStop: () -> Boolean): SessionStart {
        var base = baseSetup(shouldStop)
        val info = base.info ?: return SessionStart.Failed(base.error ?: "setup failed")
        if (info.leSupported == false) return SessionStart.Failed("This adapter does not support Bluetooth LE.")

        if (info.hciVersion >= HCI_5_0) {
            for (phys in intArrayOf(HciPhy.LE_1M or HciPhy.LE_CODED, HciPhy.LE_1M)) {
                if (shouldStop()) return SessionStart.Failed("stopped")
                val params = command(HciOpcode.LE_SET_EXT_SCAN_PARAMETERS, HciCommands.leSetExtScanParameters(config, phys), COMMAND_TIMEOUT)
                if (!params.ok) continue
                val enable = command(HciOpcode.LE_SET_EXT_SCAN_ENABLE, HciCommands.leSetExtScanEnable(true, config.filterDuplicates), COMMAND_TIMEOUT)
                if (enable.ok) {
                    scanningExtended = true
                    scanningOn = true
                    return SessionStart.Ready(info, extended = true)
                }
            }
            // A controller that was given extended commands refuses the old ones until it is reset.
            base = baseSetup(shouldStop)
            if (base.info == null) return SessionStart.Failed(base.error ?: "setup failed")
        }

        if (shouldStop()) return SessionStart.Failed("stopped")
        val params = command(HciOpcode.LE_SET_SCAN_PARAMETERS, HciCommands.leSetScanParameters(config), COMMAND_TIMEOUT)
        if (!params.ok) return SessionStart.Failed("Set scan parameters failed: ${describe(params)}")
        val enable = command(HciOpcode.LE_SET_SCAN_ENABLE, HciCommands.leSetScanEnable(true, config.filterDuplicates), COMMAND_TIMEOUT)
        if (!enable.ok) return SessionStart.Failed("Start scan failed: ${describe(enable)}")
        scanningExtended = false
        scanningOn = true
        return SessionStart.Ready(info, extended = false)
    }

    /** Reads for up to [timeoutMillis] and passes every advertising report heard to the sink. */
    fun poll(timeoutMillis: Int) {
        for (event in readEvents(timeoutMillis)) handle(event)
    }

    /** Asks the controller to stop scanning. Best effort: the adapter may already be unplugged. */
    fun stop() {
        if (!scanningOn) return
        scanningOn = false
        try {
            if (scanningExtended) command(HciOpcode.LE_SET_EXT_SCAN_ENABLE, HciCommands.leSetExtScanEnable(false, false), 1_000)
            else command(HciOpcode.LE_SET_SCAN_ENABLE, HciCommands.leSetScanEnable(false, false), 1_000)
        } catch (e: java.io.IOException) {
            // Nothing left to tell.
        }
    }

    private fun baseSetup(shouldStop: () -> Boolean): Base {
        framer.reset()
        fragments.clear()
        val reset = command(HciOpcode.RESET, HciCommands.reset(), RESET_TIMEOUT)
        if (reset.kind == Reply.Kind.TIMEOUT) {
            return Base(null, "No answer to HCI Reset. The adapter probably needs firmware this app cannot load.")
        }
        if (!reset.ok) return Base(null, "HCI Reset failed: ${describe(reset)}")
        if (shouldStop()) return Base(null, "stopped")

        var version = readVersion() ?: return Base(null, "Reading the adapter version failed.")
        var firmwareNote: String? = null

        if (RealtekFirmware.isRomWithoutFirmware(version.manufacturer, version.lmpSubversion, version.hciRevision)) {
            return Base(
                null,
                "This Realtek adapter (revision 0x%04X) needs firmware this app does not include.".format(version.hciRevision),
            )
        }
        val chip = RealtekFirmware.chipNeedingFirmware(version.manufacturer, version.lmpSubversion, version.hciRevision)
        if (chip != null) {
            val source = firmware ?: return Base(null, "This Realtek adapter needs firmware, and none is available here.")
            val failure = loadRealtekFirmware(chip, source, shouldStop)
            if (failure != null) return Base(null, failure)
            // The patched controller starts again from a reset and now reports its new version.
            val again = command(HciOpcode.RESET, HciCommands.reset(), RESET_TIMEOUT)
            if (!again.ok) return Base(null, "HCI Reset after loading firmware failed: ${describe(again)}")
            version = readVersion() ?: return Base(null, "Reading the adapter version after loading firmware failed.")
            firmwareNote = "firmware loaded"
        }
        if (shouldStop()) return Base(null, "stopped")

        val features = command(HciOpcode.READ_LOCAL_FEATURES, HciCommands.readLocalFeatures(), COMMAND_TIMEOUT)
        val le: Boolean? = if (features.ok && features.returnParams.size >= 6) {
            // Feature byte 4, bit 6: LE supported (controller).
            (features.returnParams[5].toInt() and 0x40) != 0
        } else null

        for ((opcode, packet) in listOf(
            HciOpcode.SET_EVENT_MASK to HciCommands.setEventMask(),
            HciOpcode.LE_SET_EVENT_MASK to HciCommands.leSetEventMask(),
        )) {
            if (shouldStop()) return Base(null, "stopped")
            val r = command(opcode, packet, COMMAND_TIMEOUT)
            if (!r.ok) return Base(null, "Setting the event mask failed: ${describe(r)}")
        }
        return Base(
            ControllerInfo(version.hciVersion, version.manufacturer, version.lmpSubversion, le, version.hciRevision, firmwareNote),
            null,
        )
    }

    private fun readVersion(): Version? {
        val reply = command(HciOpcode.READ_LOCAL_VERSION, HciCommands.readLocalVersion(), COMMAND_TIMEOUT)
        if (!reply.ok || reply.returnParams.size < 9) return null
        val v = reply.returnParams
        return Version(
            hciVersion = v[1].toInt() and 0xFF,
            hciRevision = (v[2].toInt() and 0xFF) or ((v[3].toInt() and 0xFF) shl 8),
            manufacturer = (v[5].toInt() and 0xFF) or ((v[6].toInt() and 0xFF) shl 8),
            lmpSubversion = (v[7].toInt() and 0xFF) or ((v[8].toInt() and 0xFF) shl 8),
        )
    }

    /** Sends the firmware patch to a Realtek adapter. Returns null on success, otherwise a sentence saying what failed. */
    private fun loadRealtekFirmware(chip: RealtekChip, source: FirmwareSource, shouldStop: () -> Boolean): String? {
        val rom = command(RealtekFirmware.OP_READ_ROM_VERSION, HciCommands.readRealtekRomVersion(), COMMAND_TIMEOUT)
        if (!rom.ok || rom.returnParams.size < 2) return "Reading the ${chip.name} chip revision failed: ${describe(rom)}"
        val romVersion = rom.returnParams[1].toInt() and 0xFF

        val file = source.read(chip.firmwarePath) ?: return "The ${chip.name} firmware file is missing from the app."
        val config = chip.configPath?.let { source.read(it) }
        val image = when (val built = RealtekFirmware.buildImage(file, config, romVersion)) {
            is RealtekFirmware.Image.Ok -> built
            is RealtekFirmware.Image.Bad -> return "Cannot use the ${chip.name} firmware: ${built.reason}."
        }
        val pieces = RealtekFirmware.pieces(image.bytes)
        for ((i, piece) in pieces.withIndex()) {
            if (shouldStop()) return "stopped"
            val r = command(RealtekFirmware.OP_DOWNLOAD, HciCommands.realtekDownload(piece), DOWNLOAD_TIMEOUT)
            if (!r.ok) return "Sending firmware to the ${chip.name} failed at piece ${i + 1} of ${pieces.size}: ${describe(r)}"
        }
        return null
    }

    private fun command(opcode: Int, packet: ByteArray, timeoutMillis: Int): Reply {
        if (!transport.sendCommand(packet)) return Reply(Reply.Kind.NOT_SENT, 0, ByteArray(0))
        val deadline = clock.nowMillis() + timeoutMillis
        while (true) {
            val remaining = deadline - clock.nowMillis()
            if (remaining <= 0) return Reply(Reply.Kind.TIMEOUT, 0, ByteArray(0))
            for (event in readEvents(minOf(remaining, WAIT_SLICE.toLong()).toInt())) {
                when {
                    event is HciEvent.CommandComplete && event.opcode == opcode ->
                        return Reply(Reply.Kind.ANSWERED, event.status, event.returnParams)
                    event is HciEvent.CommandStatus && event.opcode == opcode && event.status != 0 ->
                        return Reply(Reply.Kind.ANSWERED, event.status, ByteArray(0))
                    else -> handle(event)
                }
            }
        }
    }

    private fun readEvents(timeoutMillis: Int): List<HciEvent> {
        val bytes = transport.read(timeoutMillis) ?: return emptyList()
        val events = framer.feed(bytes).map { HciEvents.parse(it) }
        eventCount += events.size
        return events
    }

    private fun handle(event: HciEvent) {
        if (event !is HciEvent.AdvReports) return
        reportCount += event.reports.size
        for (report in event.reports) {
            val whole = assemble(report) ?: continue
            reportSink(whole)
        }
    }

    /** Joins the pieces of a long extended advertisement; returns null while pieces are still missing. */
    private fun assemble(r: AdvReport): AdvReport? {
        if (r.dataStatus == 0 && !fragments.containsKey(key(r))) return r
        val k = key(r)
        val joined = (fragments[k] ?: ByteArray(0)) + r.data
        if (r.dataStatus == 1 && joined.size <= MAX_FRAGMENTED) {
            if (fragments.size > MAX_FRAGMENT_SETS) fragments.clear()
            fragments[k] = joined
            return null
        }
        fragments.remove(k)
        return AdvReport(r.address, r.addressType, joined, r.rssi, r.isScanResponse, r.connectable, 0, r.sid)
    }

    private fun key(r: AdvReport) = r.address + "|" + r.sid + "|" + r.isScanResponse

    private fun describe(r: Reply): String = when (r.kind) {
        Reply.Kind.TIMEOUT -> "no answer"
        Reply.Kind.NOT_SENT -> "could not send"
        Reply.Kind.ANSWERED -> HciStatus.text(r.status)
    }

    private companion object {
        const val HCI_5_0 = 9
        const val RESET_TIMEOUT = 5_000
        const val COMMAND_TIMEOUT = 2_000
        const val DOWNLOAD_TIMEOUT = 3_000
        const val WAIT_SLICE = 200
        const val MAX_FRAGMENTED = 1_650
        const val MAX_FRAGMENT_SETS = 64
    }
}
