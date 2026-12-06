package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameEngineTest {
    private val day = 20_000L

    private fun apply(state: PlayerState, event: GameEvent, today: Long = day) = GameEngine.apply(state, event, today)

    @Test fun levelThresholds() {
        assertEquals(0L, GameEngine.xpForLevel(1))
        assertEquals(100L, GameEngine.xpForLevel(2))
        assertEquals(250L, GameEngine.xpForLevel(3))
        assertEquals(450L, GameEngine.xpForLevel(4))
        assertEquals(1, GameEngine.levelForXp(99))
        assertEquals(2, GameEngine.levelForXp(100))
        assertEquals(2, GameEngine.levelForXp(249))
        assertEquals(3, GameEngine.levelForXp(250))
        assertEquals(GameEngine.MAX_LEVEL, GameEngine.levelForXp(Long.MAX_VALUE / 2))
    }

    @Test fun progressWithinLevel() {
        val p = GameEngine.progress(175)
        assertEquals(2, p.level)
        assertEquals(75L, p.xpIntoLevel)
        assertEquals(150L, p.xpForNext)
        assertEquals(0.5f, p.fraction, 0.0001f)
        assertFalse(p.maxed)
    }

    @Test fun maxLevelIsFull() {
        val p = GameEngine.progress(GameEngine.xpForLevel(GameEngine.MAX_LEVEL) + 5)
        assertTrue(p.maxed)
        assertEquals(1f, p.fraction, 0.0001f)
    }

    @Test fun titlesFollowLevel() {
        assertEquals("Rookie Scanner", GameEngine.title(1))
        assertEquals("Rookie Scanner", GameEngine.title(4))
        assertEquals("Signal Hunter", GameEngine.title(5))
        assertEquals("Master of the Spectrum", GameEngine.title(100))
    }

    @Test fun firstActivityStartsADayAndPaysTheDailyBonus() {
        val r = apply(PlayerState(), GameEvent.AppOpened)
        assertEquals(1, r.state.daysActive)
        assertEquals(1, r.state.streak)
        assertEquals(day, r.state.lastActiveDay)
        assertEquals(day, r.state.startedDay)
        assertEquals(GameEngine.DAILY_BONUS_XP.toLong(), r.state.xp)
    }

    @Test fun dailyBonusIsPaidOncePerDay() {
        val first = apply(PlayerState(), GameEvent.AppOpened).state
        val second = apply(first, GameEvent.AppOpened).state
        assertEquals(first.xp, second.xp)
        assertEquals(1, second.daysActive)
    }

    @Test fun nextDayExtendsTheStreakAndAddsBonus() {
        val a = apply(PlayerState(), GameEvent.AppOpened, day).state
        val b = apply(a, GameEvent.AppOpened, day + 1)
        assertEquals(2, b.state.streak)
        assertEquals(2, b.state.daysActive)
        assertEquals((GameEngine.DAILY_BONUS_XP + GameEngine.STREAK_BONUS_XP).toLong(), b.xpGained)
    }

    @Test fun missedDayRestartsTheStreakButKeepsTheBest() {
        var s = apply(PlayerState(), GameEvent.AppOpened, day).state
        s = apply(s, GameEvent.AppOpened, day + 1).state
        s = apply(s, GameEvent.AppOpened, day + 3).state
        assertEquals(1, s.streak)
        assertEquals(2, s.bestStreak)
        assertEquals(3, s.daysActive)
    }

    @Test fun streakBonusStopsGrowing() {
        var s = PlayerState()
        var last = 0L
        for (i in 0 until 12) {
            val r = apply(s, GameEvent.AppOpened, day + i)
            s = r.state
            last = r.xpGained
        }
        assertEquals((GameEngine.DAILY_BONUS_XP + GameEngine.STREAK_BONUS_XP * GameEngine.STREAK_BONUS_MAX_STEPS).toLong(), last)
    }

    @Test fun clockSetBackChangesNothing() {
        val a = apply(PlayerState(), GameEvent.AppOpened, day).state
        val b = apply(a, GameEvent.AppOpened, day - 5)
        assertEquals(a, b.state)
        assertEquals(0L, b.xpGained)
    }

    @Test fun discoveriesGiveXpUpToTheDailyLimit() {
        var s = apply(PlayerState(), GameEvent.AppOpened).state
        val start = s.xp
        s = apply(s, GameEvent.Discoveries(30)).state
        assertEquals(30L, s.discoveries)
        assertEquals(start + 30L * GameEngine.XP_PER_DISCOVERY, s.xp)
        s = apply(s, GameEvent.Discoveries(30)).state
        assertEquals(60L, s.discoveries)
        assertEquals(start + GameEngine.DISCOVERY_REWARDS_PER_DAY.toLong() * GameEngine.XP_PER_DISCOVERY, s.xp)
    }

    @Test fun discoveryLimitStartsAgainTheNextDay() {
        var s = apply(PlayerState(), GameEvent.Discoveries(100), day).state
        val afterDay1 = s.xp
        s = apply(s, GameEvent.Discoveries(10), day + 1).state
        val bonus = (GameEngine.DAILY_BONUS_XP + GameEngine.STREAK_BONUS_XP).toLong()
        assertEquals(afterDay1 + bonus + 10L * GameEngine.XP_PER_DISCOVERY, s.xp)
    }

    @Test fun onlyNewDetectionRowsCount() {
        var s = PlayerState(lastDetectionId = 10)
        s = apply(s, GameEvent.Detections(listOf(8L, 9L, 10L))).state
        assertEquals(0L, s.alerts)
        s = apply(s, GameEvent.Detections(listOf(8L, 9L, 10L, 11L, 12L))).state
        assertEquals(2L, s.alerts)
        assertEquals(12L, s.lastDetectionId)
        s = apply(s, GameEvent.Detections(listOf(9L, 10L, 11L, 12L))).state
        assertEquals(2L, s.alerts)
    }

    @Test fun clearingHistoryDoesNotCountAgain() {
        var s = PlayerState(lastDetectionId = 12, alerts = 5)
        s = apply(s, GameEvent.Detections(emptyList())).state
        assertEquals(5L, s.alerts)
        assertEquals(12L, s.lastDetectionId)
    }

    @Test fun alertXpHasADailyLimitButAlertsStillCount() {
        val ids = (1L..15L).toList()
        val s0 = apply(PlayerState(), GameEvent.AppOpened).state
        val r = apply(s0, GameEvent.Detections(ids))
        assertEquals(15L, r.state.alerts)
        assertEquals(GameEngine.ALERT_REWARDS_PER_DAY.toLong() * GameEngine.XP_PER_ALERT, r.xpGained)
    }

    @Test fun monitoringPaysPerBlockOfMinutes() {
        var s = apply(PlayerState(), GameEvent.AppOpened).state
        val start = s.xp
        repeat(GameEngine.MINUTES_PER_XP_BLOCK - 1) { s = apply(s, GameEvent.MonitoringMinute).state }
        assertEquals(start, s.xp)
        s = apply(s, GameEvent.MonitoringMinute).state
        assertEquals(start + GameEngine.XP_PER_MONITOR_BLOCK, s.xp)
        assertEquals(GameEngine.MINUTES_PER_XP_BLOCK.toLong(), s.monitoringMinutes)
    }

    @Test fun monitoringXpHasADailyLimitButTimeStillCounts() {
        var s = apply(PlayerState(), GameEvent.AppOpened).state
        val start = s.xp
        repeat(24 * 60) { s = apply(s, GameEvent.MonitoringMinute).state }
        assertEquals(start + GameEngine.MONITOR_XP_PER_DAY, s.xp)
        assertEquals(24L * 60, s.monitoringMinutes)
    }

    @Test fun levelUpIsReported() {
        val s = PlayerState(xp = 95, lastActiveDay = day)
        val r = apply(s, GameEvent.Discoveries(1))
        assertEquals(1, r.levelBefore)
        assertEquals(2, r.levelAfter)
    }

    @Test fun seedGivesAHeadStartOnce() {
        val s = GameEngine.seed(PlayerState(), collectionCount = 3_000, historyCount = 50, newestDetectionId = 77, today = day)
        assertTrue(s.initialized)
        assertEquals(3_000L, s.discoveries)
        assertEquals(50L, s.alerts)
        assertEquals(77L, s.lastDetectionId)
        assertEquals(day, s.startedDay)
        val expected = GameEngine.SEED_DISCOVERY_CAP.toLong() * GameEngine.XP_PER_DISCOVERY +
            GameEngine.SEED_ALERT_CAP.toLong() * GameEngine.XP_PER_ALERT
        assertEquals(expected, s.xp)
        assertEquals(s, GameEngine.seed(s, 9_999, 999, 999, day + 1))
    }

    @Test fun seedKeepsWhatWasAlreadyEarned() {
        val earned = apply(PlayerState(), GameEvent.AppOpened).state
        val s = GameEngine.seed(earned, 10, 0, 0, day)
        assertEquals(earned.xp + 10L * GameEngine.XP_PER_DISCOVERY, s.xp)
        assertEquals(earned.daysActive, s.daysActive)
    }

    @Test fun achievementsComeFromTheStats() {
        val none = PlayerState()
        assertTrue(GameEngine.achievements.none { it.unlocked(none) })
        val some = PlayerState(discoveries = 150, alerts = 1, monitoringMinutes = 600, bestStreak = 7)
        val ids = GameEngine.achievements.filter { it.unlocked(some) }.map { it.id }.toSet()
        assertEquals(setOf("first_contact", "collector", "tripwire", "sentinel", "regular"), ids)
    }

    @Test fun durationText() {
        assertEquals("0m", GameEngine.duration(0))
        assertEquals("59m", GameEngine.duration(59))
        assertEquals("1h 0m", GameEngine.duration(60))
        assertEquals("12h 5m", GameEngine.duration(725))
    }
}
