package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnoozeBookTest {
    private val clock = FakeClock(10_000L)
    private val book = SnoozeBook(clock)
    private val a = "AA:BB:CC:DD:EE:FF"

    @Test fun notSnoozedByDefault() = assertFalse(book.isSnoozed(a))

    @Test fun snoozedUntilExactEndTime() {
        book.snooze(a, 60_000)
        assertTrue(book.isSnoozed(a))
        clock.advance(59_999)
        assertTrue(book.isSnoozed(a))
        clock.advance(1)
        assertFalse(book.isSnoozed(a))
    }

    @Test fun otherDevicesAreNotSnoozed() {
        book.snooze(a, 60_000)
        assertFalse(book.isSnoozed("11:22:33:44:55:66"))
    }

    @Test fun addressFormIsIgnored() {
        book.snooze("aa-bb-cc-dd-ee-ff", 60_000)
        assertTrue(book.isSnoozed(a))
    }

    @Test fun resnoozeExtendsFromNow() {
        book.snooze(a, 10_000)
        clock.advance(9_000)
        book.snooze(a, 10_000)
        clock.advance(9_000)
        assertTrue(book.isSnoozed(a))
    }

    @Test fun clearEndsSnooze() {
        book.snooze(a, 60_000)
        book.clear(a)
        assertFalse(book.isSnoozed(a))
    }
}
