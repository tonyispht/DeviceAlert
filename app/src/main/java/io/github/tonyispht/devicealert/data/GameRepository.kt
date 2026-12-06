package io.github.tonyispht.devicealert.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.tonyispht.devicealert.core.GameEngine
import io.github.tonyispht.devicealert.core.GameEvent
import io.github.tonyispht.devicealert.core.PlayerProfile
import io.github.tonyispht.devicealert.core.PlayerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate

private val Context.gameDataStore: DataStore<Preferences> by preferencesDataStore(name = "game")

/**
 * The player profile, kept on the phone only. Progress is recorded whether or not the game is shown:
 * hiding it only changes what the UI draws.
 */
class GameRepository(
    private val store: DataStore<Preferences>,
    private val scope: CoroutineScope,
    private val today: () -> Long = { LocalDate.now().toEpochDay() },
) {
    constructor(context: Context, scope: CoroutineScope) : this(context.applicationContext.gameDataStore, scope)

    val profile: Flow<PlayerProfile> = store.data.map { p -> PlayerProfile(p.toState(), p[Keys.VISIBLE] ?: true) }

    private val _levelUps = MutableSharedFlow<Int>(extraBufferCapacity = 4)

    /** The new level, each time one is reached. Collected by the UI to show a message while the game is visible. */
    val levelUps: SharedFlow<Int> = _levelUps

    /** Applies one event. Storage errors are ignored: losing a little XP must never crash the app. */
    suspend fun record(event: GameEvent) {
        var levelUp: Int? = null
        try {
            store.edit { p ->
                val result = GameEngine.apply(p.toState(), event, today())
                p.write(result.state)
                if (result.levelAfter > result.levelBefore) levelUp = result.levelAfter
            }
        } catch (e: IOException) {
            return
        }
        levelUp?.let { _levelUps.tryEmit(it) }
    }

    /** Gives a phone with an existing collection and history a head start. Does nothing after the first time. */
    suspend fun seedIfNeeded(collectionCount: Int, historyCount: Int, newestDetectionId: Long) {
        try {
            store.edit { p ->
                val seeded = GameEngine.seed(p.toState(), collectionCount, historyCount, newestDetectionId, today())
                p.write(seeded)
            }
        } catch (e: IOException) {
        }
    }

    fun setVisible(value: Boolean) {
        scope.launch {
            try {
                store.edit { it[Keys.VISIBLE] = value }
            } catch (e: IOException) {
            }
        }
    }

    fun setName(value: String) {
        val clean = value.trim().take(GameEngine.MAX_NAME)
        scope.launch {
            try {
                store.edit { it[Keys.NAME] = clean }
            } catch (e: IOException) {
            }
        }
    }

    /** Starts the profile again from zero. Keeps the name and the show/hide choice. */
    fun reset() {
        scope.launch {
            try {
                store.edit { p ->
                    val old = p.toState()
                    p.write(
                        PlayerState(
                            initialized = true,
                            name = old.name,
                            startedDay = today(),
                            lastDetectionId = old.lastDetectionId,
                        ),
                    )
                }
            } catch (e: IOException) {
            }
        }
    }

    private fun Preferences.toState() = PlayerState(
        initialized = this[Keys.INITIALIZED] ?: false,
        name = this[Keys.NAME] ?: "",
        xp = this[Keys.XP] ?: 0L,
        discoveries = this[Keys.DISCOVERIES] ?: 0L,
        alerts = this[Keys.ALERTS] ?: 0L,
        monitoringMinutes = this[Keys.MONITORING_MINUTES] ?: 0L,
        daysActive = this[Keys.DAYS_ACTIVE] ?: 0,
        streak = this[Keys.STREAK] ?: 0,
        bestStreak = this[Keys.BEST_STREAK] ?: 0,
        startedDay = this[Keys.STARTED_DAY] ?: 0L,
        lastActiveDay = this[Keys.LAST_ACTIVE_DAY] ?: 0L,
        lastDetectionId = this[Keys.LAST_DETECTION_ID] ?: 0L,
        dayDiscoveryRewards = this[Keys.DAY_DISCOVERY_REWARDS] ?: 0,
        dayAlertRewards = this[Keys.DAY_ALERT_REWARDS] ?: 0,
        dayMonitorXp = this[Keys.DAY_MONITOR_XP] ?: 0,
        minuteRemainder = this[Keys.MINUTE_REMAINDER] ?: 0,
        locates = this[Keys.LOCATES] ?: 0L,
        connects = this[Keys.CONNECTS] ?: 0L,
        rings = this[Keys.RINGS] ?: 0L,
        learned = this[Keys.LEARNED] ?: 0L,
        analyses = this[Keys.ANALYSES] ?: 0L,
        guardAlerts = this[Keys.GUARD_ALERTS] ?: 0L,
        dayActionRewards = this[Keys.DAY_ACTION_REWARDS] ?: 0,
    )

    private fun MutablePreferences.write(s: PlayerState) {
        this[Keys.INITIALIZED] = s.initialized
        this[Keys.NAME] = s.name
        this[Keys.XP] = s.xp
        this[Keys.DISCOVERIES] = s.discoveries
        this[Keys.ALERTS] = s.alerts
        this[Keys.MONITORING_MINUTES] = s.monitoringMinutes
        this[Keys.DAYS_ACTIVE] = s.daysActive
        this[Keys.STREAK] = s.streak
        this[Keys.BEST_STREAK] = s.bestStreak
        this[Keys.STARTED_DAY] = s.startedDay
        this[Keys.LAST_ACTIVE_DAY] = s.lastActiveDay
        this[Keys.LAST_DETECTION_ID] = s.lastDetectionId
        this[Keys.DAY_DISCOVERY_REWARDS] = s.dayDiscoveryRewards
        this[Keys.DAY_ALERT_REWARDS] = s.dayAlertRewards
        this[Keys.DAY_MONITOR_XP] = s.dayMonitorXp
        this[Keys.MINUTE_REMAINDER] = s.minuteRemainder
        this[Keys.LOCATES] = s.locates
        this[Keys.CONNECTS] = s.connects
        this[Keys.RINGS] = s.rings
        this[Keys.LEARNED] = s.learned
        this[Keys.ANALYSES] = s.analyses
        this[Keys.GUARD_ALERTS] = s.guardAlerts
        this[Keys.DAY_ACTION_REWARDS] = s.dayActionRewards
    }

    private object Keys {
        val VISIBLE = booleanPreferencesKey("game_visible")
        val INITIALIZED = booleanPreferencesKey("initialized")
        val NAME = stringPreferencesKey("name")
        val XP = longPreferencesKey("xp")
        val DISCOVERIES = longPreferencesKey("discoveries")
        val ALERTS = longPreferencesKey("alerts")
        val MONITORING_MINUTES = longPreferencesKey("monitoring_minutes")
        val DAYS_ACTIVE = intPreferencesKey("days_active")
        val STREAK = intPreferencesKey("streak")
        val BEST_STREAK = intPreferencesKey("best_streak")
        val STARTED_DAY = longPreferencesKey("started_day")
        val LAST_ACTIVE_DAY = longPreferencesKey("last_active_day")
        val LAST_DETECTION_ID = longPreferencesKey("last_detection_id")
        val DAY_DISCOVERY_REWARDS = intPreferencesKey("day_discovery_rewards")
        val DAY_ALERT_REWARDS = intPreferencesKey("day_alert_rewards")
        val DAY_MONITOR_XP = intPreferencesKey("day_monitor_xp")
        val MINUTE_REMAINDER = intPreferencesKey("minute_remainder")
        val LOCATES = longPreferencesKey("locates")
        val CONNECTS = longPreferencesKey("connects")
        val RINGS = longPreferencesKey("rings")
        val LEARNED = longPreferencesKey("learned")
        val ANALYSES = longPreferencesKey("analyses")
        val GUARD_ALERTS = longPreferencesKey("guard_alerts")
        val DAY_ACTION_REWARDS = intPreferencesKey("day_action_rewards")
    }
}
