package io.github.tonyispht.devicealert.core

import io.github.tonyispht.devicealert.core.follow.FollowBook
import io.github.tonyispht.devicealert.core.follow.FollowCodec
import io.github.tonyispht.devicealert.core.follow.FollowLevel
import io.github.tonyispht.devicealert.core.follow.FollowScoring
import io.github.tonyispht.devicealert.core.safety.DultProtocol
import io.github.tonyispht.devicealert.core.safety.NfcTagInfo
import io.github.tonyispht.devicealert.core.safety.PinLock
import io.github.tonyispht.devicealert.core.safety.Sweep
import io.github.tonyispht.devicealert.core.safety.SweepItem
import io.github.tonyispht.devicealert.core.safety.SweepVerdict
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyFeaturesTest {
    private val minute = 60_000L

    private fun FollowBook.hear(atMinute: Int, position: Pair<Double, Double>? = null, day: Long = 1, key: String = "k") =
        observe(key, "AA:BB:CC:DD:EE:01", "Tag", true, atMinute * minute, day, position)

    @Test fun aNeighborThatNeverMovesStaysLow() {
        val book = FollowBook()
        for (day in 1L..5L) for (m in 0..120) book.hear((day * 1000).toInt() + m, 40.0 to -80.0, day)
        val score = FollowScoring.score(book.all.single())
        assertEquals(FollowLevel.LOW, score.level)
        assertTrue(score.value <= 25)
    }

    @Test fun aTagThatComesAlongOnADriveScoresHigh() {
        val book = FollowBook()
        // One mile every two minutes for 30 minutes.
        for (m in 0..30) book.hear(m, 40.0 + m * 0.0072 to -80.0)
        val record = book.all.single()
        assertTrue(FollowScoring.miles(record.points) > 10)
        assertEquals(FollowLevel.STRONG, FollowScoring.score(record).level)
    }

    @Test fun longBreaksDoNotCountAsTimeTogether() {
        val book = FollowBook()
        book.hear(0)
        book.hear(2)
        book.hear(500)
        assertEquals(2 * minute, book.all.single().togetherMillis)
    }

    @Test fun memorySurvivesSavingAndLoading() {
        val book = FollowBook()
        book.observe("k\tx", "AA:BB:CC:DD:EE:01", "Odd | name\n", false, 5, 1, 1.5 to -2.5, "Home")
        val back = FollowCodec.decode(FollowCodec.encode(book.all) + "\nbroken line")
        assertEquals(1, back.size)
        assertEquals("Odd | name ", back[0].label)
        assertEquals(setOf("Home"), back[0].places)
        assertEquals(1, back[0].points.size)
    }

    @Test fun briefAndOldRecordsArePruned() {
        val book = FollowBook()
        book.hear(0, key = "brief")
        for (m in 0..20) book.hear(m, key = "long")
        book.prune(2 * 86_400_000L)
        assertEquals(listOf("long"), book.all.map { it.key })
        book.prune(20 * 86_400_000L)
        assertTrue(book.all.isEmpty())
    }

    @Test fun positionsCanBeForgotten() {
        val book = FollowBook()
        book.hear(0, 1.0 to 1.0)
        book.forgetPositions()
        assertTrue(book.all.single().points.isEmpty())
    }

    @Test fun sweepNeverCallsAFailedScanClear() {
        assertEquals(SweepVerdict.COULD_NOT_SCAN, Sweep.verdict(emptyList(), 0, seconds = 0))
        assertEquals(SweepVerdict.HEARD_NOTHING, Sweep.verdict(emptyList(), 0, seconds = 180))
        assertEquals(SweepVerdict.NONE_HEARD, Sweep.verdict(emptyList(), 4, seconds = 180))
        assertEquals(SweepVerdict.TOO_SHORT, Sweep.verdict(emptyList(), 4, seconds = 5))
        val tag = SweepItem("A", "Tag", -60, tracker = true)
        assertEquals(SweepVerdict.CHECK, Sweep.verdict(listOf(tag), 4, seconds = 5))
        assertEquals(SweepVerdict.FOLLOWING, Sweep.verdict(listOf(tag.copy(level = FollowLevel.STRONG)), 4, seconds = 180))
    }

    @Test fun trackerSoundCommandsAreLittleEndian() {
        assertArrayEquals(byteArrayOf(0x00, 0x03), DultProtocol.command(DultProtocol.SOUND_START))
        assertArrayEquals(byteArrayOf(0x01, 0x03), DultProtocol.command(DultProtocol.SOUND_STOP))
        val ok = byteArrayOf(0x02, 0x03, 0x00, 0x03, 0x00, 0x00)
        assertEquals(0, DultProtocol.responseStatus(ok, DultProtocol.SOUND_START))
        val refused = byteArrayOf(0x02, 0x03, 0x00, 0x03, -1, -1)
        assertEquals(0xFFFF, DultProtocol.responseStatus(refused, DultProtocol.SOUND_START))
        assertNull(DultProtocol.responseStatus(byteArrayOf(0x03, 0x03), DultProtocol.SOUND_START))
    }

    @Test fun onlyRealMakerLinksAreNamed() {
        assertTrue(NfcTagInfo.of("https://found.apple.com/airtag?pid=5500").maker!!.startsWith("Apple"))
        assertNull(NfcTagInfo.of("https://found.apple.com.example.net/x").maker)
        assertNull(NfcTagInfo.of("https://eviltile.com/x").maker)
        assertNull(NfcTagInfo.of("https://sites.google.com/view/anyones-page").maker)
        assertFalse(NfcTagInfo.of("tel:12345").canOpen)
        assertFalse(NfcTagInfo.of("intent://x#Intent;end").canOpen)
    }

    @Test fun pinRulesAndSlowingDownGuesses() {
        assertTrue(PinLock.valid("1234"))
        assertFalse(PinLock.valid("123"))
        assertFalse(PinLock.valid("12a4"))
        val salt = ByteArray(16) { it.toByte() }
        val hash = PinLock.hash("1234", salt)
        assertTrue(PinLock.matches("1234", salt, hash))
        assertFalse(PinLock.matches("1235", salt, hash))
        assertEquals(0L, PinLock.waitMillis(4))
        assertEquals(30_000L, PinLock.waitMillis(5))
        assertEquals(60_000L, PinLock.waitMillis(6))
        assertEquals(15 * minute, PinLock.waitMillis(100))
    }
}
