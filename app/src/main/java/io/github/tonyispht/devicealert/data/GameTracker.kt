package io.github.tonyispht.devicealert.data

import io.github.tonyispht.devicealert.core.GameEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Feeds the player profile from things the app already does. It lives in [io.github.tonyispht.devicealert.AppContainer],
 * not in a screen, so progress keeps counting with the app closed and with the game hidden.
 */
class GameTracker(
    private val game: GameRepository,
    private val scope: CoroutineScope,
    private val history: Flow<List<DetectionEntity>>,
    private val newDevices: Flow<Set<String>>,
    private val seen: SeenDeviceRepository,
    /** True while the monitoring service is running. */
    private val monitoring: Flow<Boolean>,
    private val minuteMillis: Long = 60_000L,
) {
    fun start() {
        scope.launch {
            // First run: count what is already there before listening for anything new.
            runCatching {
                val rows = history.first()
                game.seedIfNeeded(seen.count(), rows.size, rows.maxOfOrNull { it.id } ?: 0L)
            }
            launch { runCatching { newDevices.collect { game.record(GameEvent.Discoveries(it.size)) } } }
            launch { runCatching { history.collect { rows -> game.record(GameEvent.Detections(rows.filter { it.kind != io.github.tonyispht.devicealert.core.AlertKind.CLUSTER_QUIET.name }.map { it.id })) } } }
            launch {
                monitoring.distinctUntilChanged().collectLatest { running ->
                    if (running) {
                        while (true) {
                            delay(minuteMillis)
                            game.record(GameEvent.MonitoringMinute)
                        }
                    }
                }
            }
        }
    }
}
