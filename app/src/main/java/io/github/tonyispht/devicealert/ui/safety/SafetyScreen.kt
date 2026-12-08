package io.github.tonyispht.devicealert.ui.safety

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.core.AppSettings
import io.github.tonyispht.devicealert.core.MacAddress
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.core.TrackerWatch
import io.github.tonyispht.devicealert.core.follow.FollowLevel
import io.github.tonyispht.devicealert.core.follow.FollowRecord
import io.github.tonyispht.devicealert.core.follow.FollowScoring
import io.github.tonyispht.devicealert.core.safety.Sweep
import io.github.tonyispht.devicealert.core.safety.SweepItem
import io.github.tonyispht.devicealert.scan.NearbyDevice
import io.github.tonyispht.devicealert.scan.NearbyStatus
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.nearby.DeviceActions
import io.github.tonyispht.devicealert.ui.nearby.NearbyViewModel
import io.github.tonyispht.devicealert.ui.theme.Neon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private fun levelColor(level: FollowLevel) = when (level) {
    FollowLevel.STRONG -> Neon.Magenta
    FollowLevel.POSSIBLE -> Neon.Cyan
    FollowLevel.LOW -> Neon.TextDim
}

/** The sweep in progress or last finished. Held by the view model, so Locate and the map replay do not lose it. */
class SweepState {
    var sweeping by mutableStateOf(false)
    var swept by mutableStateOf(false)
    var elapsed by mutableIntStateOf(0)
    val found = mutableStateMapOf<String, SweepItem>()
    val heard = mutableStateMapOf<String, Boolean>()

    /** When the sweep began, so that only what was heard since then counts. */
    var started = 0L

    fun start(nowMillis: Long) {
        found.clear()
        heard.clear()
        swept = false
        elapsed = 0
        started = nowMillis
        sweeping = true
    }

    fun finish() {
        sweeping = false
        swept = true
    }
}

/** One place for "Am I being tracked?": the sweep, follower memory and reading a found tag. */
@Composable
fun SafetyScreen(
    nearby: NearbyViewModel,
    actions: DeviceActions,
    onLocate: (NearbyDevice) -> Unit,
    onReplay: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as DeviceAlertApp).container
    val scope = rememberCoroutineScope()
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(AppSettings())
    val records by container.followController.records.collectAsStateWithLifecycle()
    val mine by nearby.ignored.collectAsStateWithLifecycle()
    val status by nearby.status.collectAsStateWithLifecycle()
    val paused by nearby.paused.collectAsStateWithLifecycle()

    var readingTag by remember { mutableStateOf(false) }
    if (readingTag) {
        BackHandler { readingTag = false }
        NfcScreen(onClose = { readingTag = false })
        return
    }

    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { actions.stopRing() } }
    val sweep = nearby.sweep
    val found = sweep.found
    val heard = sweep.heard
    var confirmClear by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            container.followController.publish()
            delay(5_000)
        }
    }

    LaunchedEffect(sweep.sweeping) {
        if (!sweep.sweeping) return@LaunchedEffect
        val started = sweep.started
        while (sweep.elapsed < Sweep.SECONDS) {
            val now = MonotonicClock.nowMillis()
            for (d in nearby.allNow()) {
                // Only what was heard during this sweep counts.
                if (d.lastSeenMillis < started || now - d.lastSeenMillis > 10_000) continue
                heard[d.address] = true
                if (nearby.ignored.value.contains(d.address)) {
                    found.remove(d.address)
                    continue
                }
                val tracker = TrackerWatch.isTracker(nearby.identify(d))
                val record = container.followController.find(MacAddress.normalize(d.address) ?: d.address)
                val score = record?.let { FollowScoring.score(it) }
                val level = score?.level ?: FollowLevel.LOW
                if (!tracker && level == FollowLevel.LOW) continue
                val old = found[d.address]
                found[d.address] = SweepItem(
                    d.address, nearby.names.value.find(d.address, d.name)?.name ?: d.name ?: nearby.identify(d).title ?: d.address,
                    maxOf(d.rssi, old?.rssi ?: d.rssi), tracker, level, score?.reasons.orEmpty(),
                )
            }
            delay(1_000)
            // Only time spent really scanning counts, so a sweep left in the background does not finish by itself.
            if (nearby.status.value == NearbyStatus.SCANNING) sweep.elapsed++
        }
        sweep.finish()
    }

    @Composable
    fun DeviceButtons(address: String, record: FollowRecord?) {
        val device = nearby.nearbyNow(address)
        FlowRow {
            if (device != null) {
                TextButton(onClick = { onLocate(device) }) { Text("Locate") }
                if (actions.canRing(device, nearby.identify(device))) {
                    TextButton(onClick = { actions.toggleRing(device) }, enabled = actions.ringBusy == null) {
                        Text(if (actions.ringing == address) "Stop ringing" else "Ring")
                    }
                }
            }
            if (record != null && record.points.size >= 2) TextButton(onClick = { onReplay(address) }) { Text("Replay on map") }
            TextButton(onClick = {
                val label = record?.label ?: found[address]?.label ?: address
                scope.launch { container.ignoredDeviceRepository.add(address, label) }
                found.remove(address)
            }) { Text("This is mine") }
            if (record != null) TextButton(onClick = { container.followController.forget(record.key) }) { Text("Forget") }
        }
        actions.note(address)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Neon.Cyan) }
    }

    val followers = records.filter { !mine.contains(it.address) }
        .map { it to FollowScoring.score(it) }
        .filter { it.second.level != FollowLevel.LOW || it.first.tracker }
        .sortedByDescending { it.second.value }
        .take(30)

    LazyColumn(
        Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onClose) { Text("BACK") }
                Text("SAFETY", style = MaterialTheme.typography.titleLarge, color = Neon.Green)
            }
        }
        item {
            NeonPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("AM I BEING TRACKED?", style = MaterialTheme.typography.titleMedium, color = Neon.Cyan)
                    Text(
                        "A ${Sweep.SECONDS / 60} minute check. Keep this screen open and move slowly around your bag, clothes or car.",
                        style = MaterialTheme.typography.bodySmall, color = Neon.TextDim,
                    )
                    if (sweep.sweeping) {
                        LinearProgressIndicator(progress = { sweep.elapsed.coerceAtMost(Sweep.SECONDS) / Sweep.SECONDS.toFloat() }, modifier = Modifier.fillMaxWidth())
                        Text("${sweep.elapsed} s · heard ${heard.size} devices · ${found.size} to check", style = MaterialTheme.typography.bodyMedium)
                        if (status != NearbyStatus.SCANNING) Text("Not scanning right now. Check Bluetooth, location and permissions.", color = Neon.Magenta)
                        OutlinedButton(onClick = { sweep.finish() }) { Text("STOP") }
                    } else {
                        Button(onClick = {
                            if (paused) nearby.setPaused(false) else nearby.onResume()
                            sweep.start(MonotonicClock.nowMillis())
                        }) { Text(if (sweep.swept) "SWEEP AGAIN" else "START SWEEP") }
                    }
                    if (sweep.swept) {
                        val verdict = Sweep.verdict(found.values.toList(), heard.size, sweep.elapsed)
                        Text(verdict.title, style = MaterialTheme.typography.titleMedium, color = Neon.Magenta)
                        Text(verdict.advice, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        items(Sweep.sort(found.values), key = { "sweep-" + it.address }) { item ->
            NeonPanel(Modifier.fillMaxWidth(), accent = levelColor(item.level)) {
                Column(Modifier.padding(8.dp)) {
                    Text(item.label, style = MaterialTheme.typography.titleSmall)
                    Text(
                        (listOf(if (item.tracker) "Tracker-type" else item.level.label, "${item.rssi} dBm") + item.reasons).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = Neon.TextDim,
                    )
                    DeviceButtons(item.address, container.followController.find(item.address))
                }
            }
        }
        item {
            NeonPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("FOUND A TAG?", style = MaterialTheme.typography.titleMedium, color = Neon.Cyan)
                    OutlinedButton(onClick = { readingTag = true }) { Text("READ IT WITH NFC") }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("FOLLOWED ME", style = MaterialTheme.typography.titleMedium, color = Neon.Cyan)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = settings.followMemory,
                        onClick = { scope.launch { container.settingsRepository.setFollowMemory(!settings.followMemory) } },
                        label = { Text("Remember") },
                    )
                    FilterChip(
                        selected = settings.locationLog,
                        onClick = { scope.launch { container.settingsRepository.setLocationLog(!settings.locationLog) } },
                        label = { Text("Record location") },
                    )
                }
                Text(
                    "Scores come from time, distance, separate areas and separate days. They are guesses, not proof. " +
                        (if (settings.locationLog) "" else "Turn on Record location to score distance and replay it on the map. ") +
                        "Some tags change address about once a day and then start over.",
                    style = MaterialTheme.typography.bodySmall, color = Neon.TextDim,
                )
                if (followers.isEmpty()) Text("Nothing stands out yet. This fills up while the app scans.", style = MaterialTheme.typography.bodySmall)
            }
        }
        items(followers, key = { "follow-" + it.first.key }) { (record, score) ->
            NeonPanel(Modifier.fillMaxWidth(), accent = levelColor(score.level)) {
                Column(Modifier.padding(8.dp)) {
                    Text("${record.label} · ${score.value}/100 · ${score.level.label}", style = MaterialTheme.typography.titleSmall)
                    Text(score.reasons.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
                    Text(
                        "Last heard " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(record.lastMillis)),
                        style = MaterialTheme.typography.bodySmall, color = Neon.TextDim,
                    )
                    DeviceButtons(record.address, record)
                }
            }
        }
        if (records.isNotEmpty()) item { TextButton(onClick = { confirmClear = true }) { Text("Clear follower memory") } }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear follower memory?") },
            text = { Text("This cannot be undone.") },
            confirmButton = { TextButton(onClick = { confirmClear = false; container.followController.clear() }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}
