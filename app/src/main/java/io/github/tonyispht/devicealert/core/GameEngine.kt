package io.github.tonyispht.devicealert.core

/**
 * Everything the player profile remembers. Plain data, so the rules in [GameEngine] can be unit tested without Android.
 * Days are epoch days (days since 1970-01-01) in the phone's own time zone.
 */
data class PlayerState(
    /** False until the profile was seeded from what the app already collected. */
    val initialized: Boolean = false,
    val name: String = "",
    val xp: Long = 0L,
    /** Devices added to the collection. Counts every new device, even past the daily XP limit. */
    val discoveries: Long = 0L,
    /** Watch-list detections. */
    val alerts: Long = 0L,
    val monitoringMinutes: Long = 0L,
    val daysActive: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val startedDay: Long = 0L,
    val lastActiveDay: Long = 0L,
    /** Highest detection history row already counted, so a row is never counted twice. */
    val lastDetectionId: Long = 0L,
    /** Daily counters. They start again at zero on the first activity of a new day. */
    val dayDiscoveryRewards: Int = 0,
    val dayAlertRewards: Int = 0,
    val dayMonitorXp: Int = 0,
    /** Monitored minutes not yet worth XP. */
    val minuteRemainder: Int = 0,
    /** Things done with a device, counted for goals. Each is also worth a little XP, with a daily limit. */
    val locates: Long = 0L,
    val connects: Long = 0L,
    val rings: Long = 0L,
    val learned: Long = 0L,
    val analyses: Long = 0L,
    val guardAlerts: Long = 0L,
    val dayActionRewards: Int = 0,
)

/** What the UI shows: the stored state plus the switch that hides the game. Progress counts either way. */
data class PlayerProfile(
    val state: PlayerState = PlayerState(),
    val visible: Boolean = true,
)

sealed interface GameEvent {
    /** New devices were added to the collection. */
    data class Discoveries(val count: Int) : GameEvent

    /** Row ids of the detection history. Rows above [PlayerState.lastDetectionId] are new. */
    data class Detections(val ids: List<Long>) : GameEvent

    /** One minute passed while the monitoring service was running. */
    object MonitoringMinute : GameEvent

    /** The app was opened. Keeps the daily streak going. */
    object AppOpened : GameEvent

    /** Something done with a device: located, connected to, rung, taught, analysed, or a guard alert. */
    data class Action(val kind: GameAction) : GameEvent
}

enum class GameAction { LOCATE, CONNECT, RING, LEARN, ANALYZE, GUARD_ALERT }

data class GameResult(
    val state: PlayerState,
    val xpGained: Long,
    val levelBefore: Int,
    val levelAfter: Int,
)

data class LevelProgress(
    val level: Int,
    val xpIntoLevel: Long,
    val xpForNext: Long,
    val maxed: Boolean,
) {
    val fraction: Float
        get() = if (maxed || xpForNext <= 0L) 1f else (xpIntoLevel.toFloat() / xpForNext.toFloat()).coerceIn(0f, 1f)
}

data class Achievement(
    val id: String,
    val title: String,
    val description: String,
    val unlocked: (PlayerState) -> Boolean,
)

/**
 * The rules of the game. Pure functions: the same state, event and day always give the same result.
 *
 * XP comes from things the app does anyway: finding new devices, alerts, monitoring time, and coming back each day.
 * Daily limits stop devices that change address (phones, watches) from farming XP.
 */
object GameEngine {
    const val XP_PER_DISCOVERY = 5
    const val DISCOVERY_REWARDS_PER_DAY = 40
    const val XP_PER_ALERT = 25
    const val ALERT_REWARDS_PER_DAY = 10
    const val MINUTES_PER_XP_BLOCK = 5
    const val XP_PER_MONITOR_BLOCK = 2
    const val MONITOR_XP_PER_DAY = 100
    const val DAILY_BONUS_XP = 20
    const val STREAK_BONUS_XP = 5
    const val STREAK_BONUS_MAX_STEPS = 6
    const val XP_PER_ACTION = 3
    const val ACTION_REWARDS_PER_DAY = 15
    const val MAX_LEVEL = 100
    const val MAX_NAME = 20

    /** An existing collection and history count for a head start, up to these many items each. */
    const val SEED_DISCOVERY_CAP = 100
    const val SEED_ALERT_CAP = 20

    private val titles = listOf(
        1 to "Rookie Scanner",
        5 to "Signal Hunter",
        10 to "Airwave Tracker",
        15 to "Spectrum Ranger",
        20 to "Packet Whisperer",
        30 to "Beacon Master",
        40 to "Ghost in the Air",
        50 to "Radio Legend",
        75 to "Ether Sage",
        100 to "Master of the Spectrum",
    )

    /** Total XP needed to reach [level]. Level 1 needs none; each level costs 50 more than the one before. */
    fun xpForLevel(level: Int): Long {
        val n = (level.coerceIn(1, MAX_LEVEL) - 1).toLong()
        return 100L * n + 25L * n * (n - 1)
    }

    fun levelForXp(xp: Long): Int {
        var level = 1
        while (level < MAX_LEVEL && xp >= xpForLevel(level + 1)) level++
        return level
    }

    fun progress(xp: Long): LevelProgress {
        val level = levelForXp(xp)
        if (level >= MAX_LEVEL) return LevelProgress(level, 0L, 0L, true)
        val base = xpForLevel(level)
        return LevelProgress(level, xp - base, xpForLevel(level + 1) - base, false)
    }

    fun title(level: Int): String =
        titles.lastOrNull { level >= it.first }?.second ?: titles.first().second

    /** "45m" or "12h 5m". */
    fun duration(minutes: Long): String =
        if (minutes < 60) "${minutes}m" else "${minutes / 60}h ${minutes % 60}m"

    /** A head start for a phone that already has a collection and history. Runs once. */
    fun seed(state: PlayerState, collectionCount: Int, historyCount: Int, newestDetectionId: Long, today: Long): PlayerState {
        if (state.initialized) return state
        val discoveries = collectionCount.coerceAtLeast(0)
        val alerts = historyCount.coerceAtLeast(0)
        val xp = minOf(discoveries, SEED_DISCOVERY_CAP).toLong() * XP_PER_DISCOVERY +
            minOf(alerts, SEED_ALERT_CAP).toLong() * XP_PER_ALERT
        return state.copy(
            initialized = true,
            xp = state.xp + xp,
            discoveries = state.discoveries + discoveries,
            alerts = state.alerts + alerts,
            lastDetectionId = maxOf(state.lastDetectionId, newestDetectionId),
            startedDay = if (state.startedDay == 0L) today else state.startedDay,
        )
    }

    fun apply(state: PlayerState, event: GameEvent, today: Long): GameResult {
        val levelBefore = levelForXp(state.xp)
        var s = state
        var gained = 0L

        // First activity of a new day: count the day, keep or restart the streak, pay the daily bonus.
        // A clock set back to an earlier day changes nothing.
        if (today > s.lastActiveDay) {
            val continues = s.lastActiveDay != 0L && s.lastActiveDay == today - 1
            val streak = if (continues) s.streak + 1 else 1
            s = s.copy(
                lastActiveDay = today,
                daysActive = s.daysActive + 1,
                streak = streak,
                bestStreak = maxOf(s.bestStreak, streak),
                startedDay = if (s.startedDay == 0L) today else s.startedDay,
                dayDiscoveryRewards = 0,
                dayAlertRewards = 0,
                dayMonitorXp = 0,
                dayActionRewards = 0,
            )
            gained += DAILY_BONUS_XP + STREAK_BONUS_XP * minOf(streak - 1, STREAK_BONUS_MAX_STEPS)
        }

        when (event) {
            is GameEvent.Discoveries -> {
                val n = event.count.coerceAtLeast(0)
                val rewarded = minOf(n, DISCOVERY_REWARDS_PER_DAY - s.dayDiscoveryRewards).coerceAtLeast(0)
                s = s.copy(discoveries = s.discoveries + n, dayDiscoveryRewards = s.dayDiscoveryRewards + rewarded)
                gained += rewarded.toLong() * XP_PER_DISCOVERY
            }
            is GameEvent.Detections -> {
                val fresh = event.ids.count { it > s.lastDetectionId }
                val newest = event.ids.maxOrNull() ?: s.lastDetectionId
                val rewarded = minOf(fresh, ALERT_REWARDS_PER_DAY - s.dayAlertRewards).coerceAtLeast(0)
                s = s.copy(
                    alerts = s.alerts + fresh,
                    lastDetectionId = maxOf(s.lastDetectionId, newest),
                    dayAlertRewards = s.dayAlertRewards + rewarded,
                )
                gained += rewarded.toLong() * XP_PER_ALERT
            }
            GameEvent.MonitoringMinute -> {
                s = s.copy(monitoringMinutes = s.monitoringMinutes + 1, minuteRemainder = s.minuteRemainder + 1)
                if (s.minuteRemainder >= MINUTES_PER_XP_BLOCK) {
                    val give = minOf(XP_PER_MONITOR_BLOCK, MONITOR_XP_PER_DAY - s.dayMonitorXp).coerceAtLeast(0)
                    s = s.copy(minuteRemainder = 0, dayMonitorXp = s.dayMonitorXp + give)
                    gained += give
                }
            }
            GameEvent.AppOpened -> Unit
            is GameEvent.Action -> {
                s = when (event.kind) {
                    GameAction.LOCATE -> s.copy(locates = s.locates + 1)
                    GameAction.CONNECT -> s.copy(connects = s.connects + 1)
                    GameAction.RING -> s.copy(rings = s.rings + 1)
                    GameAction.LEARN -> s.copy(learned = s.learned + 1)
                    GameAction.ANALYZE -> s.copy(analyses = s.analyses + 1)
                    GameAction.GUARD_ALERT -> s.copy(guardAlerts = s.guardAlerts + 1)
                }
                if (s.dayActionRewards < ACTION_REWARDS_PER_DAY) {
                    s = s.copy(dayActionRewards = s.dayActionRewards + 1)
                    gained += XP_PER_ACTION
                }
            }
        }

        s = s.copy(xp = s.xp + gained)
        return GameResult(s, gained, levelBefore, levelForXp(s.xp))
    }

    /** Goals shown on the profile. Worked out from the stats, so nothing extra is stored. */
    val achievements: List<Achievement> = listOf(
        Achievement("first_contact", "First contact", "Find your first device.") { it.discoveries >= 1 },
        Achievement("collector", "Collector", "Find 100 devices.") { it.discoveries >= 100 },
        Achievement("hoarder", "Signal hoarder", "Find 1,000 devices.") { it.discoveries >= 1_000 },
        Achievement("tripwire", "Tripwire", "Get your first alert.") { it.alerts >= 1 },
        Achievement("watchdog", "Watchdog", "Get 25 alerts.") { it.alerts >= 25 },
        Achievement("sentinel", "Sentinel", "Monitor for 10 hours in total.") { it.monitoringMinutes >= 600 },
        Achievement("always_on", "Always on", "Monitor for 100 hours in total.") { it.monitoringMinutes >= 6_000 },
        Achievement("regular", "Regular", "Reach a 7-day streak.") { it.bestStreak >= 7 },
        Achievement("dedicated", "Dedicated", "Reach a 30-day streak.") { it.bestStreak >= 30 },
        Achievement("veteran", "Veteran", "Reach level 10.") { levelForXp(it.xp) >= 10 },
        Achievement("hot_and_cold", "Hot and cold", "Locate a device.") { it.locates >= 1 },
        Achievement("tracker", "Tracker", "Locate 25 devices.") { it.locates >= 25 },
        Achievement("ring_ring", "Ring ring", "Make a device ring.") { it.rings >= 1 },
        Achievement("handshake", "Handshake", "Connect to 10 devices.") { it.connects >= 10 },
        Achievement("teacher", "Teacher", "Teach the app 5 device types.") { it.learned >= 5 },
        Achievement("analyst", "Analyst", "Open the analysis of 10 devices.") { it.analyses >= 10 },
        Achievement("night_watch", "Night watch", "Get an alert from the Guard.") { it.guardAlerts >= 1 },
    )
}
