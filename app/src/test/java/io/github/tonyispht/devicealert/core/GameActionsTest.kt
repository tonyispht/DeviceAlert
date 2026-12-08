package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameActionsTest {
    @Test fun everyActionCountsAndPays() {
        var s = PlayerState(initialized = true, lastActiveDay = 10, startedDay = 10, daysActive = 1, streak = 1, bestStreak = 1)
        repeat(200) { s = GameEngine.apply(s, GameEvent.Action(GameAction.LOCATE), 10).state }
        assertEquals(200L, s.locates)
        assertEquals(200L * GameEngine.XP_PER_ACTION, s.xp)
    }

    @Test fun newAchievementsUnlock() {
        fun ok(id: String, s: PlayerState) = GameEngine.achievements.first { it.id == id }.unlocked(s)
        assertFalse(ok("hot_and_cold", PlayerState()))
        assertTrue(ok("hot_and_cold", PlayerState(locates = 1)))
        assertTrue(ok("night_watch", PlayerState(guardAlerts = 1)))
        assertTrue(ok("analyst", PlayerState(analyses = 10)))
    }
}
