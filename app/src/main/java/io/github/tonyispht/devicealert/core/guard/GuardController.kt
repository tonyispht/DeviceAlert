package io.github.tonyispht.devicealert.core.guard

import android.content.Context
import io.github.tonyispht.devicealert.core.Clock
import io.github.tonyispht.devicealert.core.Detection
import io.github.tonyispht.devicealert.core.MatchType
import io.github.tonyispht.devicealert.core.WatchEntry
import io.github.tonyispht.devicealert.scan.WifiScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class GuardLogLine(val atMillis: Long, val alert: GuardAlert)

data class GuardUiState(
    val enabled: Boolean = false,
    val phase: GuardPhase = GuardPhase.OFF,
    val baselineSize: Int = 0,
    val places: Int = 0,
    val tracked: Int = 0,
    val config: GuardConfig = GuardConfig(),
    val log: List<GuardLogLine> = emptyList(),
    val lastSampleMillis: Long = 0L,
    val note: String? = null,
)

/**
 * Runs the [GuardEngine] while the app is open and scanning: the scanner screen hands over what it hears, Wi-Fi gives the
 * place, and alerts go through the normal alert path. It does not scan on its own, so it stops when the app is closed.
 */
class GuardController(
    context: Context,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val raise: (Detection) -> Unit,
    private val onAlert: (GuardAlert) -> Unit = {},
) {
    private val store = GuardStore(context)
    private val wifi = WifiScanner(context, scope)
    private val engine = GuardEngine(store.config, store.baseline)
    private var job: Job? = null
    private var latest: List<GuardDevice> = emptyList()
    private var latestAt = 0L
    private var wifiSet: Set<String> = emptySet()
    private val log = ArrayList<GuardLogLine>()

    private val _state = MutableStateFlow(GuardUiState(enabled = store.enabled, config = store.config, baselineSize = store.baseline.size))
    val state: StateFlow<GuardUiState> = _state.asStateFlow()

    init {
        if (store.enabled) scope.launch { start() }
    }

    /** Called by the scanner screen each time its list refreshes. */
    fun offer(devices: List<GuardDevice>) {
        latest = devices
        latestAt = clock.nowMillis()
    }

    fun setEnabled(on: Boolean) {
        store.enabled = on
        if (on) start() else stop()
    }

    fun setConfig(config: GuardConfig) {
        store.config = config
        engine.config = config
        publish()
    }

    fun relearn() {
        engine.restartLearning(clock.nowMillis())
        store.baseline = emptySet()
        publish()
    }

    private fun start() {
        if (job != null) return
        engine.start(clock.nowMillis())
        if (wifi.problem() == null) wifi.start { sightings -> wifiSet = sightings.map { it.bssid }.toSet() }
        job = scope.launch {
            while (true) {
                delay(GuardEngine.SAMPLE_SECONDS * 1000L)
                tick()
            }
        }
        publish()
    }

    private fun stop() {
        job?.cancel()
        job = null
        wifi.stop()
        engine.stop()
        publish()
    }

    private fun tick() {
        val now = clock.nowMillis()
        if (now - latestAt > 3 * GuardEngine.SAMPLE_SECONDS * 1000L) {
            publish(note = "Waiting for the scanner. Keep the app open on the home screen.")
            return
        }
        val alerts = engine.sample(now, latest, wifiSet)
        store.baseline = engine.baseline
        for (a in alerts) {
            log.add(0, GuardLogLine(System.currentTimeMillis(), a))
            while (log.size > 50) log.removeAt(log.size - 1)
            onAlert(a)
            val entry = WatchEntry(
                id = if (a.kind == GuardKind.TRACKER) -3001L else -3000L,
                label = "Guard: " + a.label + " (" + a.detail + ")",
                matchType = MatchType.MAC,
                matchValue = a.key,
            )
            raise(Detection(entry, a.key, a.label, 0))
        }
        publish(lastSample = now)
    }

    private fun publish(lastSample: Long? = null, note: String? = null) {
        val now = clock.nowMillis()
        _state.value = GuardUiState(
            enabled = store.enabled,
            phase = engine.phase(now),
            baselineSize = engine.baseline.size,
            places = engine.placeCount,
            tracked = engine.trackedCount,
            config = engine.config,
            log = log.toList(),
            lastSampleMillis = lastSample ?: _state.value.lastSampleMillis,
            note = note,
        )
    }
}
