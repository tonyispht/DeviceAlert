package io.github.tonyispht.devicealert.core.hci

import io.github.tonyispht.devicealert.core.Clock
import io.github.tonyispht.devicealert.core.ScanModeSetting
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

class HciCommandsTest {
    @Test fun commandPacketHasOpcodeLittleEndianThenLength() {
        assertArrayEquals(b(0x03, 0x0C, 0x00), HciCommands.reset())
        assertArrayEquals(b(0x0C, 0x20, 0x02, 0x01, 0x00), HciCommands.leSetScanEnable(true, false))
    }

    @Test fun legacyScanParametersCarryIntervalAndWindow() {
        val c = HciScanConfig.forMode(ScanModeSetting.LOW_LATENCY)
        assertArrayEquals(b(0x0B, 0x20, 0x07, 0x01, 0x30, 0x00, 0x30, 0x00, 0x00, 0x00), HciCommands.leSetScanParameters(c))
    }

    @Test fun extendedParametersRepeatPerPhy() {
        val c = HciScanConfig(interval = 0x0060, window = 0x0030)
        val both = HciCommands.leSetExtScanParameters(c, HciPhy.LE_1M or HciPhy.LE_CODED)
        assertEquals(3 + 3 + 5 + 5, both.size)
        assertEquals(0x05, both[3 + 2].toInt())
        val one = HciCommands.leSetExtScanParameters(c, HciPhy.LE_1M)
        assertEquals(3 + 3 + 5, one.size)
    }

    @Test fun eventMasksEnableLeMetaAndReports() {
        val m = HciCommands.setEventMask()
        assertEquals(0x20, m[3 + 7].toInt())
        val le = HciCommands.leSetEventMask()
        assertEquals(0x02, le[3].toInt() and 0x02)
        assertEquals(0x10, le[4].toInt() and 0x10)
    }
}

class HciEventTest {
    private val legacy = b(
        0x3E, 0x0F, 0x02, 0x01, 0x00, 0x00,
        0x66, 0x55, 0x44, 0x33, 0x22, 0x11,
        0x03, 0x02, 0x01, 0x06,
        0xC4,
    )

    @Test fun framerJoinsPiecesAndSplitsEvents() {
        val f = HciEventFramer()
        assertEquals(0, f.feed(legacy.copyOfRange(0, 5)).size)
        assertEquals(0, f.feed(legacy.copyOfRange(5, 10)).size)
        val done = f.feed(legacy.copyOfRange(10, legacy.size) + b(0x0E, 0x04, 0x01, 0x03, 0x0C, 0x00))
        assertEquals(2, done.size)
        assertArrayEquals(legacy, done[0])
    }

    @Test fun commandCompleteHasOpcodeAndStatus() {
        val e = HciEvents.parse(b(0x0E, 0x04, 0x01, 0x03, 0x0C, 0x00)) as HciEvent.CommandComplete
        assertEquals(HciOpcode.RESET, e.opcode)
        assertEquals(0, e.status)
    }

    @Test fun commandStatusHasStatusFirst() {
        val e = HciEvents.parse(b(0x0F, 0x04, 0x01, 0x01, 0x0B, 0x20)) as HciEvent.CommandStatus
        assertEquals(0x200B, e.opcode)
        assertEquals(1, e.status)
    }

    @Test fun legacyAdvertisingReportReadsAddressDataAndRssi() {
        val e = HciEvents.parse(legacy) as HciEvent.AdvReports
        assertEquals(1, e.reports.size)
        val r = e.reports[0]
        assertEquals("11:22:33:44:55:66", r.address)
        assertEquals(-60, r.rssi)
        assertEquals(3, r.data.size)
        assertTrue(r.connectable)
        assertFalse(r.isScanResponse)
    }

    @Test fun scanResponseIsRecognized() {
        val p = legacy.copyOf(); p[4] = 0x04
        val r = (HciEvents.parse(p) as HciEvent.AdvReports).reports[0]
        assertTrue(r.isScanResponse)
    }

    @Test fun truncatedReportDoesNotCrash() {
        val e = HciEvents.parse(legacy.copyOfRange(0, 12)) as HciEvent.AdvReports
        assertEquals(0, e.reports.size)
    }

    @Test fun extendedReportReadsHeaderFields() {
        val data = b(0x02, 0x09, 0x41, 0x42)
        val head = b(
            0x3E, 0, 0x0D, 0x01,
            0x13, 0x00, // event type: connectable, scannable, legacy
            0x01, 0x66, 0x55, 0x44, 0x33, 0x22, 0x11, // random address
            0x01, 0x00, 0x07, 0x7F, 0xCE, // phys, sid 7, tx power, rssi -50
            0x00, 0x00, 0x00, 0, 0, 0, 0, 0, 0, // periodic interval, direct address type and address
            data.size,
        ) + data
        head[1] = (head.size - 2).toByte()
        val r = (HciEvents.parse(head) as HciEvent.AdvReports).reports[0]
        assertEquals("11:22:33:44:55:66", r.address)
        assertEquals(-50, r.rssi)
        assertEquals(7, r.sid)
        assertEquals(1, r.addressType)
        assertTrue(r.connectable)
        assertEquals(4, r.data.size)
    }
}

class AdvParserTest {
    @Test fun readsNameFlagsTxPowerManufacturerAndUuids() {
        val data = b(
            0x02, 0x01, 0x06,
            0x05, 0x09, 'T'.code, 'a'.code, 'g'.code, '1'.code,
            0x02, 0x0A, 0xFC,
            0x05, 0xFF, 0x4C, 0x00, 0x10, 0x05,
            0x03, 0x03, 0x0F, 0x18,
            0x05, 0x16, 0xF9, 0xFE, 0xAA, 0xBB,
        )
        val p = AdvParser.parse(data)
        assertEquals("Tag1", p.name)
        assertEquals(6, p.flags)
        assertEquals(-4, p.txPower)
        assertEquals("1005", p.manufacturerHex[0x004C])
        assertTrue(p.serviceUuids.contains("180f"))
        assertEquals("aabb", p.serviceDataHex["fef9"])
        assertTrue(p.serviceUuids.contains("fef9"))
    }

    @Test fun completeNameBeatsShortName() {
        val data = b(0x03, 0x08, 'A'.code, 'B'.code, 0x04, 0x09, 'A'.code, 'B'.code, 'C'.code)
        assertEquals("ABC", AdvParser.parse(data).name)
    }

    @Test fun cutOffStructureStopsParsingWithoutCrash() {
        val p = AdvParser.parse(b(0x02, 0x01, 0x06, 0x09, 0x09, 'A'.code))
        assertEquals(6, p.flags)
        assertNull(p.name)
    }

    @Test fun full128BitUuidOnBaseBecomesShort() {
        val base = b(0xFB, 0x34, 0x9B, 0x5F, 0x80, 0x00, 0x00, 0x80, 0x00, 0x10, 0x00, 0x00, 0x0F, 0x18, 0x00, 0x00)
        val p = AdvParser.parse(b(17, 0x07) + base)
        assertEquals(listOf("180f"), p.serviceUuids)
    }

    @Test fun otherSixteenByteUuidKeepsFullForm() {
        val u = ByteArray(16) { (it + 1).toByte() }
        val p = AdvParser.parse(b(17, 0x07) + u)
        assertEquals("100f0e0d-0c0b-0a09-0807-060504030201", p.serviceUuids[0])
    }
}

class AdvertMergerTest {
    private fun report(addr: String, data: ByteArray, rsp: Boolean = false, rssi: Int = -60) =
        AdvReport(addr, 1, data, rssi, rsp, true)

    private val name = b(0x04, 0x09, 'A'.code, 'B'.code, 'C'.code)

    @Test fun scanResponseNameIsMergedIntoLaterPackets() {
        val m = AdvertMerger()
        val first = m.onReport(report("AA:BB:CC:DD:EE:01", b(0x02, 0x01, 0x06)), 0)
        assertNotNull(first)
        assertNull(first!!.name)
        assertNull(m.onReport(report("AA:BB:CC:DD:EE:01", name, rsp = true), 10)) // too soon
        val later = m.onReport(report("AA:BB:CC:DD:EE:01", b(0x02, 0x01, 0x06)), 400)
        assertEquals("ABC", later!!.name)
    }

    @Test fun repeatsAreThrottledButRefreshedAfterAWhile() {
        val m = AdvertMerger()
        val adv = b(0x02, 0x01, 0x06)
        assertNotNull(m.onReport(report("AA:BB:CC:DD:EE:02", adv), 0))
        assertNull(m.onReport(report("AA:BB:CC:DD:EE:02", adv), 500))
        assertNotNull(m.onReport(report("AA:BB:CC:DD:EE:02", adv, rssi = -70), 1_000))
    }

    @Test fun changedDataPassesAfterMinimumGap() {
        val m = AdvertMerger()
        assertNotNull(m.onReport(report("AA:BB:CC:DD:EE:03", b(0x03, 0xFF, 0x4C, 0x00)), 0))
        assertNull(m.onReport(report("AA:BB:CC:DD:EE:03", b(0x04, 0xFF, 0x4C, 0x00, 0x01)), 100))
        assertNotNull(m.onReport(report("AA:BB:CC:DD:EE:03", b(0x04, 0xFF, 0x4C, 0x00, 0x01)), 300))
    }

    @Test fun observationCarriesNameAndManufacturer() {
        val m = AdvertMerger()
        val p = m.onReport(report("AA:BB:CC:DD:EE:04", name + b(0x04, 0xFF, 0x4C, 0x00, 0x09)), 0)!!
        val o = p.toObservation()
        assertEquals("ABC", o.scanRecordName)
        assertEquals("09", o.manufacturerHex[0x004C])
    }
}

class HciScanSessionTest {
    private class FakeClock : Clock { var now = 0L; override fun nowMillis() = now }

    /** A controller that answers commands from a table of status codes; unknown opcodes get 0x01. */
    private class FakeController(val clock: FakeClock, val statusFor: (Int) -> Int?, val hciVersion: Int = 9, val le: Boolean = true) : HciTransport {
        val sent = ArrayList<Int>()
        private val queue = ArrayDeque<ByteArray>()
        override fun sendCommand(packet: ByteArray): Boolean {
            val opcode = (packet[0].toInt() and 0xFF) or ((packet[1].toInt() and 0xFF) shl 8)
            sent.add(opcode)
            val status = statusFor(opcode) ?: return true // silent controller
            val ret: ByteArray = when (opcode) {
                HciOpcode.READ_LOCAL_VERSION -> b(status, hciVersion, 0, 0, 0x08, 0x0A, 0x00, 0x34, 0x12)
                HciOpcode.READ_LOCAL_FEATURES -> b(status, 0, 0, 0, 0, if (le) 0x40 else 0, 0, 0, 0)
                else -> b(status)
            }
            val lo = opcode and 0xFF; val hi = (opcode shr 8) and 0xFF
            queue.add(b(0x0E, 3 + ret.size, 1, lo, hi) + ret)
            return true
        }
        override fun read(timeoutMillis: Int): ByteArray? {
            if (queue.isNotEmpty()) return queue.removeFirst()
            clock.now += timeoutMillis
            return null
        }
        fun inject(bytes: ByteArray) = queue.add(bytes)
    }

    private val advEvent = b(0x3E, 0x0F, 0x02, 0x01, 0x00, 0x00, 0x66, 0x55, 0x44, 0x33, 0x22, 0x11, 0x03, 0x02, 0x01, 0x06, 0xC4)

    @Test fun legacyControllerSetsUpInOrderAndDeliversReports() {
        val clock = FakeClock()
        val c = FakeController(clock, { if (it == HciOpcode.LE_SET_EXT_SCAN_PARAMETERS) null else 0 }, hciVersion = 7)
        val heard = ArrayList<AdvReport>()
        val s = HciScanSession(c, clock) { heard.add(it) }
        val r = s.start(HciScanConfig.forMode(ScanModeSetting.BALANCED)) { false }
        assertTrue(r is SessionStart.Ready)
        assertFalse((r as SessionStart.Ready).extended)
        assertEquals(
            listOf(HciOpcode.RESET, HciOpcode.READ_LOCAL_VERSION, HciOpcode.READ_LOCAL_FEATURES, HciOpcode.SET_EVENT_MASK,
                HciOpcode.LE_SET_EVENT_MASK, HciOpcode.LE_SET_SCAN_PARAMETERS, HciOpcode.LE_SET_SCAN_ENABLE),
            c.sent,
        )
        c.inject(advEvent)
        s.poll(100)
        assertEquals(1, heard.size)
        assertEquals("11:22:33:44:55:66", heard[0].address)
    }

    @Test fun modernControllerUsesExtendedScanning() {
        val clock = FakeClock()
        val c = FakeController(clock, { 0 })
        val s = HciScanSession(c, clock) { }
        val r = s.start(HciScanConfig.forMode(ScanModeSetting.BALANCED)) { false } as SessionStart.Ready
        assertTrue(r.extended)
        assertEquals("Bluetooth 5.0, CSR", r.info.describe())
        assertEquals(HciOpcode.LE_SET_EXT_SCAN_ENABLE, c.sent.last())
    }

    @Test fun refusedExtendedScanningResetsThenFallsBackToLegacy() {
        val clock = FakeClock()
        val c = FakeController(clock, { if (it == HciOpcode.LE_SET_EXT_SCAN_PARAMETERS) 0x01 else 0 })
        val s = HciScanSession(c, clock) { }
        val r = s.start(HciScanConfig.forMode(ScanModeSetting.BALANCED)) { false } as SessionStart.Ready
        assertFalse(r.extended)
        assertEquals(2, c.sent.count { it == HciOpcode.RESET })
        assertEquals(HciOpcode.LE_SET_SCAN_ENABLE, c.sent.last())
    }

    @Test fun silentControllerFailsWithFirmwareHint() {
        val clock = FakeClock()
        val s = HciScanSession(FakeController(clock, { null }), clock) { }
        val r = s.start(HciScanConfig.forMode(ScanModeSetting.BALANCED)) { false }
        assertTrue(r is SessionStart.Failed)
        assertTrue((r as SessionStart.Failed).reason.contains("firmware"))
    }

    @Test fun controllerWithoutLeIsRejected() {
        val clock = FakeClock()
        val s = HciScanSession(FakeController(clock, { 0 }, le = false), clock) { }
        val r = s.start(HciScanConfig.forMode(ScanModeSetting.BALANCED)) { false }
        assertTrue(r is SessionStart.Failed)
    }

    @Test fun reportsArrivingWhileWaitingForAnAnswerAreKept() {
        val clock = FakeClock()
        val c = FakeController(clock, { 0 }, hciVersion = 7)
        c.inject(advEvent)
        val heard = ArrayList<AdvReport>()
        val s = HciScanSession(c, clock) { heard.add(it) }
        s.start(HciScanConfig.forMode(ScanModeSetting.BALANCED)) { false }
        assertEquals(1, heard.size)
    }
}
