package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanRateLimiterTest {
    private val clock = FakeClock(5_000L)
    private val limiter = ScanRateLimiter(clock) // 4 starts per 30 s

    @Test fun allowsFourStartsThenBlocksFifth() {
        repeat(4) { assertTrue("start ${it + 1}", limiter.tryAcquire()) }
        assertFalse(limiter.tryAcquire())
    }

    @Test fun blockedAttemptsAreNotRecorded() {
        repeat(4) { limiter.tryAcquire() }
        repeat(10) { assertFalse(limiter.tryAcquire()) }
        clock.advance(30_000)
        assertTrue(limiter.tryAcquire()) // only the original four had to expire
    }

    @Test fun windowBoundaryIsExact() {
        repeat(4) { limiter.tryAcquire() } // all at t0
        clock.advance(29_999)
        assertFalse(limiter.tryAcquire())
        clock.advance(1) // exactly 30 s
        assertTrue(limiter.tryAcquire())
    }

    @Test fun windowIsRolling() {
        limiter.tryAcquire() // t0
        clock.advance(10_000)
        limiter.tryAcquire() // t0+10
        clock.advance(10_000)
        limiter.tryAcquire() // t0+20
        clock.advance(5_000)
        limiter.tryAcquire() // t0+25
        assertFalse(limiter.tryAcquire()) // t0+25, four within 30 s
        clock.advance(5_000) // t0+30: the first expires
        assertTrue(limiter.tryAcquire())
        assertFalse(limiter.tryAcquire()) // t0+10,20,25,30 all still in window
    }

    @Test fun millisUntilAllowedIsZeroWhenUnderLimit() {
        repeat(3) { limiter.tryAcquire() }
        assertEquals(0L, limiter.millisUntilAllowed())
    }

    @Test fun millisUntilAllowedCountsDownToOldestExpiry() {
        limiter.tryAcquire() // t0
        clock.advance(5_000)
        repeat(3) { limiter.tryAcquire() } // t0+5
        assertEquals(25_000L, limiter.millisUntilAllowed())
        clock.advance(24_999)
        assertEquals(1L, limiter.millisUntilAllowed())
        clock.advance(1)
        assertEquals(0L, limiter.millisUntilAllowed())
        assertTrue(limiter.tryAcquire())
    }

    @Test fun millisUntilAllowedDoesNotRecord() {
        repeat(3) { limiter.tryAcquire() }
        repeat(10) { limiter.millisUntilAllowed() }
        assertTrue(limiter.tryAcquire())
        assertFalse(limiter.tryAcquire())
    }

    @Test fun customLimits() {
        val l = ScanRateLimiter(clock, maxStarts = 1, windowMillis = 1_000)
        assertTrue(l.tryAcquire())
        assertFalse(l.tryAcquire())
        clock.advance(1_000)
        assertTrue(l.tryAcquire())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositiveMax() { ScanRateLimiter(clock, maxStarts = 0) }
}
