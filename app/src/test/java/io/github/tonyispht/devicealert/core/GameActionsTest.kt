package io.github.tonyispht.devicealert.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameActionsTest {
    @Test fun actionsCountAndPayWithDailyLimit() {
        var s = PlayerState(initialized = true, lastActiveDay = 10, startedDay = 10, daysActive = 1, streak = 1, bestStreak = 1)
        repeat(20) { s = GameEngine.apply(s, GameEvent.Action(GameAction.LOCATE), 10).state }
        assertEquals(20L, s.locates)
        assertEquals(GameEngine.ACTION_REWARDS_PER_DAY, s.dayActionRewards)
        assertEquals(15L * GameEngine.XP_PER_ACTION, s.xp)
        s = GameEngine.apply(s, GameEvent.Action(GameAction.RING), 11).state
        assertEquals(1, s.dayActionRewards) // a new day starts the count again
    }

    @Test fun newAchievementsUnlock() {
        fun ok(id: String, s: PlayerState) = GameEngine.achievements.first { it.id == id }.unlocked(s)
        assertFalse(ok("hot_and_cold", PlayerState()))
        assertTrue(ok("hot_and_cold", PlayerState(locates = 1)))
        assertTrue(ok("night_watch", PlayerState(guardAlerts = 1)))
        assertTrue(ok("analyst", PlayerState(analyses = 10)))
    }
}
