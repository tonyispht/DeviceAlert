package io.github.tonyispht.devicealert.ui.home

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.MatchType
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.core.ReadinessId
import io.github.tonyispht.devicealert.core.ReadinessItem
import io.github.tonyispht.devicealert.core.ScanPlanner
import io.github.tonyispht.devicealert.service.ServiceNotifications
import io.github.tonyispht.devicealert.ui.common.LiveBadge
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.common.PulseDot
import io.github.tonyispht.devicealert.ui.common.RadarPulse
import io.github.tonyispht.devicealert.ui.common.SectionLabel
import io.github.tonyispht.devicealert.ui.common.SignalBars
import io.github.tonyispht.devicealert.ui.nearby.CompactDeviceRow
import io.github.tonyispht.devicealert.ui.nearby.LocateScreen
import io.github.tonyispht.devicealert.ui.nearby.NearbyControls
import io.github.tonyispht.devicealert.ui.nearby.NearbyDialogs
import io.github.tonyispht.devicealert.ui.nearby.NearbyViewModel
import io.github.tonyispht.devicealert.ui.nearby.matchesFor
import io.github.tonyispht.devicealert.ui.nearby.rememberDeviceActions
import io.github.tonyispht.devicealert.ui.nearby.rememberNearbyUiState
import io.github.tonyispht.devicealert.ui.theme.Neon
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenWatchList: () -> Unit,
    nearby: NearbyViewModel,
    vehicles: io.github.tonyispht.devicealert.ui.vehicles.VehiclesViewModel? = null,
    onPickDevice: (MatchType, String, String) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSensors: () -> Unit = {},
    onOpenCollection: () -> Unit = {},
    onOpenVehicles: () -> Unit = {},
    onOpenMap: () -> Unit = {},
    onReplay: (String) -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenUpdates: () -> Unit,
    /** The level card from the player profile. Not drawn unless [showPlayerCard] is true. */
    showPlayerCard: Boolean = false,
    playerCard: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val devices by nearby.devices.collectAsStateWithLifecycle()
    val entries by nearby.entries.collectAsStateWithLifecycle()
    val names by nearby.names.collectAsStateWithLifecycle()
    val models by nearby.resolvedModels.collectAsStateWithLifecycle()
    val revision by nearby.identifierRevision.collectAsStateWithLifecycle()
    val linked by nearby.linked.collectAsStateWithLifecycle()
    val trackers by nearby.trackers.collectAsStateWithLifecycle()
    val newDevices by nearby.newDevices.collectAsStateWithLifecycle()
    val mineSet by nearby.ignored.collectAsStateWithLifecycle()
    val singleLine by nearby.singleLine.collectAsStateWithLifecycle()
    val noNetworks = remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList<io.github.tonyispht.devicealert.core.WifiNetwork>()) }
    val wifiNetworks by (vehicles?.networks ?: noNetworks).collectAsStateWithLifecycle()
    val nearbyPaused by nearby.paused.collectAsStateWithLifecycle()
    val nearbyCategory by nearby.category.collectAsStateWithLifecycle()
    val carsOn = state.settings.vehicleWifi && vehicles != null
    // Vehicle Wi-Fi networks join the main list while the switch is on and the list is not paused.
    val carRows = if (carsOn && (nearbyCategory == null || nearbyCategory == io.github.tonyispht.devicealert.core.DeviceCategory.VEHICLES)) {
        wifiNetworks.filter { it.match != null }
    } else emptyList()
    val ui = rememberNearbyUiState()
    // Coming back from a map replay lands on the Safety screen again.
    var backToSafety by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { if (backToSafety) { ui.safety = true; backToSafety = false } }
    val sensorsNearby by nearby.sensorsNearby.collectAsStateWithLifecycle()
    val clusters by (context.applicationContext as io.github.tonyispht.devicealert.DeviceAlertApp)
        .container.clusterController.state.collectAsStateWithLifecycle()
    val actions = rememberDeviceActions(nearby)
    val now by produceState(MonotonicClock.nowMillis()) {
        while (true) {
            delay(1_000)
            value = MonotonicClock.nowMillis()
        }
    }
    val carNearby = carsOn && wifiNetworks.any { it.match != null && now - it.lastSeenMillis < io.github.tonyispht.devicealert.core.WifiNetworkBook.DEFAULT_FORGET_MILLIS }

    // AppRoot runs the scan; coming back to Home also retries it, for example after a permission was just granted.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshReadiness()
        nearby.onResume()
        onPauseOrDispose { }
    }
    LifecycleResumeEffect(carsOn, nearbyPaused) {
        if (carsOn && !nearbyPaused) vehicles?.onResume()
        onPauseOrDispose { vehicles?.stop() }
    }

    fun openSettings(intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun openAppDetails() = openSettings(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()),
    )

    // After a permission request returns, re-read state. If it was denied, send the user to app settings.
    val requestPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        viewModel.refreshReadiness()
        if (results.isNotEmpty() && results.values.any { !it }) openAppDetails()
    }

    fun fix(id: ReadinessId) {
        when (id) {
            ReadinessId.WATCH_LIST -> onOpenWatchList()
            ReadinessId.BLUETOOTH_SCAN -> requestPermissions.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN))
            ReadinessId.BLUETOOTH_CONNECT -> requestPermissions.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
            ReadinessId.LOCATION_PERMISSION -> requestPermissions.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            )
            ReadinessId.BACKGROUND_LOCATION ->
                requestPermissions.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
            ReadinessId.NOTIFICATIONS ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    requestPermissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                } else {
                    // Android 12 has no runtime permission; the switch is in the app's notification settings.
                    openSettings(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                }
            ReadinessId.BLUETOOTH_ON -> openSettings(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            ReadinessId.LOCATION_SERVICES -> openSettings(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            ReadinessId.ALARM_VOLUME -> openSettings(Intent(Settings.ACTION_SOUND_SETTINGS))
            ReadinessId.DO_NOT_DISTURB -> openSettings(Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS))
            ReadinessId.EXACT_ALARM -> openAppDetails()
            ReadinessId.BATTERY -> openSettings(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri()),
            )
        }
    }

    val app = context.applicationContext as io.github.tonyispht.devicealert.DeviceAlertApp
    val locateRequest by app.container.locateRequests.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(locateRequest) {
        val address = locateRequest ?: return@LaunchedEffect
        ui.radar = false
        ui.clusters = false
        ui.guard = false
        ui.analyzing = null
        // Not heard yet is fine: Locate waits for it.
        ui.locating = nearby.nearbyNow(address)
            ?: io.github.tonyispht.devicealert.scan.NearbyDevice(address, null, -100, MonotonicClock.nowMillis())
        app.container.locateRequests.value = null
    }

    if (ui.radar) {
        BackHandler { ui.radar = false }
        io.github.tonyispht.devicealert.ui.nearby.RadarScreen(nearby, onOpenAnalysis = { ui.radar = false; ui.analyzing = it }, onClose = { ui.radar = false })
        return
    }
    if (ui.clusters) {
        BackHandler { ui.clusters = false }
        io.github.tonyispht.devicealert.ui.cluster.ClustersScreen(onClose = { ui.clusters = false })
        return
    }
    if (ui.guard) {
        BackHandler { ui.guard = false }
        io.github.tonyispht.devicealert.ui.guard.GuardScreen(onClose = { ui.guard = false })
        return
    }
    val analyzeTarget = ui.analyzing
    if (analyzeTarget != null) {
        BackHandler { ui.analyzing = null }
        io.github.tonyispht.devicealert.ui.nearby.AnalysisScreen(device = analyzeTarget, onClose = { ui.analyzing = null })
        return
    }
    val locateTarget = ui.locating
    // Safety stays "open" behind Locate, so closing Locate returns to it.
    if (ui.safety && locateTarget == null) {
        BackHandler { ui.safety = false }
        io.github.tonyispht.devicealert.ui.safety.SafetyScreen(
            nearby = nearby,
            actions = actions,
            onLocate = { actions.stopRing(); ui.locating = it },
            onReplay = { backToSafety = true; onReplay(it) },
            onClose = { ui.safety = false },
        )
        return
    }
    if (locateTarget != null) {
        BackHandler { ui.locating = null }
        LocateScreen(viewModel = nearby, target = locateTarget, onClose = { ui.locating = null })
    } else {
        Surface(modifier = modifier.fillMaxSize(), color = Color.Transparent) {
            LazyColumn(
                modifier = Modifier.safeDrawingPadding(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(if (singleLine) 2.dp else 6.dp),
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "> " + stringResource(R.string.home_title).uppercase(),
                                style = MaterialTheme.typography.titleLarge,
                                color = Neon.Green,
                                fontWeight = FontWeight.Bold,
                            )
                            val versionName = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() }
                            if (versionName != null) Text("v$versionName", style = MaterialTheme.typography.labelSmall, color = Neon.TextDim)
                        }
                        ClockAndBattery()
                        LiveBadge()
                    }
                }
                if (showPlayerCard) item { playerCard() }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        NavTile(R.string.nav_tile_watch, onOpenWatchList, Modifier.weight(1f))
                        NavTile(R.string.nav_tile_history, onOpenHistory, Modifier.weight(1f))
                        NavTile(R.string.nav_tile_sensors, onOpenSensors, Modifier.weight(1f), glow = Neon.Green.takeIf { sensorsNearby })
                        NavTile(R.string.nav_tile_collection, onOpenCollection, Modifier.weight(1f))
                        if (state.settings.vehicleWifi) NavTile(R.string.nav_tile_vehicles, onOpenVehicles, Modifier.weight(1f), glow = Neon.Magenta.takeIf { carNearby })
                        NavTile(R.string.nav_tile_settings, onOpenSettings, Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        NavTile(R.string.nav_tile_radar, { ui.radar = true }, Modifier.weight(1f))
                        NavTile(R.string.nav_tile_safety, { ui.safety = true }, Modifier.weight(1f))
                        NavTile(R.string.nav_tile_guard, { ui.guard = true }, Modifier.weight(1f))
                        NavTile(R.string.nav_tile_map, onOpenMap, Modifier.weight(1f))
                        NavTile(
                            R.string.nav_tile_clusters, { ui.clusters = true }, Modifier.weight(1f),
                            // Red for a safety cluster, which is listed first; otherwise the colour of its group.
                            glow = clusters.hits.firstOrNull()?.let { io.github.tonyispht.devicealert.ui.cluster.clusterColor(it.def.group) },
                        )
                    }
                }
                items(clusters.hits.take(3), key = { "cluster-" + it.def.id }) { hit ->
                    val color = io.github.tonyispht.devicealert.ui.cluster.clusterColor(hit.def.group)
                    NeonPanel(modifier = Modifier.fillMaxWidth().clickable { ui.clusters = true }, accent = color) {
                        Text(
                            "${hit.confidence.label}: ${hit.def.title} · " + hit.evidence.joinToString(", ") { it.clue },
                            Modifier.padding(8.dp), style = MaterialTheme.typography.labelMedium, color = color,
                        )
                    }
                }
                item { StatusCard(state, onToggle = { if (state.snapshot.serviceRunning) viewModel.stop() else viewModel.start() }) }
                if (!state.snapshot.serviceRunning) {
                    if (!state.canStart) item { Text(stringResource(R.string.home_start_blocked), style = MaterialTheme.typography.bodySmall) }
                    if (state.settings.monitoringDesired) item { Text(stringResource(R.string.home_was_running), style = MaterialTheme.typography.bodySmall) }
                    if (state.startFailed) {
                        item { Text(stringResource(R.string.home_start_failed), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                state.updateVersion?.let { v ->
                    item {
                        NeonPanel(modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenUpdates), accent = Neon.Magenta) {
                            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                PulseDot(Neon.Magenta, 8.dp)
                                Text(
                                    "  " + stringResource(R.string.update_available, v),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Neon.Magenta,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(stringResource(R.string.update_view).uppercase(), style = MaterialTheme.typography.labelMedium, color = Neon.Magenta)
                            }
                        }
                    }
                }
                if (state.hardwareFilterCount > ScanPlanner.FILTER_WARNING_THRESHOLD) {
                    item {
                        Text(
                            stringResource(R.string.home_filter_warning, state.hardwareFilterCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                // Items that are OK are hidden; only what still needs attention is listed.
                val pending = state.readiness.filter { !it.ok }
                if (pending.isNotEmpty()) {
                    item { SectionLabel(stringResource(R.string.home_checklist_title), "${pending.size}") }
                    items(pending, key = { it.id }) { item ->
                        ReadinessRow(item, enabledFix = fixEnabled(item, state.readiness)) { fix(item.id) }
                    }
                }
                item { NearbyControls(nearby, devices.size + carRows.size) }
                items(carRows, key = { "wifi-" + it.bssid }) { network ->
                    if (singleLine) io.github.tonyispht.devicealert.ui.nearby.SingleLineVehicleRow(network, now, onClick = onOpenVehicles)
                    else io.github.tonyispht.devicealert.ui.nearby.VehicleNetworkRow(network, now, onClick = onOpenVehicles)
                }
                if (devices.isEmpty() && carRows.isEmpty()) {
                    item { Text(stringResource(R.string.nearby_empty), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim) }
                }
                items(devices, key = { it.address }) { device ->
                    val identity = remember(device, models[device.address], revision) { nearby.identify(device) }
                    val isMine = mineSet.contains(device.address)
                    val isWatched = matchesFor(device, io.github.tonyispht.devicealert.core.MineRules.entriesFor(entries, isMine), identity).isNotEmpty()
                    if (singleLine) {
                        io.github.tonyispht.devicealert.ui.nearby.SingleLineDeviceRow(device, identity, names.find(device.address, device.name)?.name, device.address in trackers, device.address in newDevices, isWatched, isMine, now) { ui.picked = device }
                    } else {
                        CompactDeviceRow(device, identity, names.find(device.address, device.name)?.name, linked[device.address]?.size ?: 0, device.address in trackers, device.address in newDevices, isWatched, now, models[device.address], actions, onLocate = { actions.stopRing(); ui.locating = device }, mine = isMine) { ui.picked = device }
                    }
                }
            }
        }
    }
    NearbyDialogs(nearby, ui, entries, now, onPickDevice, actions)
}

/** The phone's time and battery level, kept current without polling the battery. */
@Composable
private fun ClockAndBattery() {
    val context = LocalContext.current
    fun timeText() = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
    val time by produceState(timeText()) {
        while (true) {
            value = timeText()
            delay(10_000)
        }
    }
    fun read(i: Intent?): Pair<Int?, Boolean> {
        val pct = i?.let { io.github.tonyispht.devicealert.core.BatteryInfo.percent(it.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1), it.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1)) }
        val status = i?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
        return pct to (status == android.os.BatteryManager.BATTERY_STATUS_CHARGING || status == android.os.BatteryManager.BATTERY_STATUS_FULL)
    }
    var battery by remember { mutableStateOf(read(context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)))) }
    androidx.compose.runtime.DisposableEffect(context) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, intent: Intent) {
                battery = read(intent)
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            context, receiver, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    val (pct, charging) = battery
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(end = 10.dp)) {
        Text(time, style = MaterialTheme.typography.labelMedium, color = Neon.Cyan)
        if (pct != null) {
            Text(
                (if (charging) "⚡" else "") + "$pct%",
                style = MaterialTheme.typography.labelMedium,
                color = when {
                    charging -> Neon.Green
                    pct <= 15 -> Neon.Red
                    pct <= 30 -> Color(0xFFFFE600)
                    else -> Neon.Green
                },
            )
        }
    }
}

@Composable
private fun NavTile(label: Int, onClick: () -> Unit, modifier: Modifier = Modifier, glow: Color? = null) {
    // 0 when nothing is found; otherwise it breathes between a faint and a bright glow.
    val pulse = if (glow == null) 0f else {
        val transition = rememberInfiniteTransition(label = "tile")
        val a by transition.animateFloat(0.15f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "glow")
        a
    }
    NeonPanel(modifier = modifier.clickable(onClick = onClick), accent = glow ?: Neon.Cyan) {
        val light = glow?.let { Modifier.background(it.copy(alpha = 0.45f * pulse)).border(2.dp, it.copy(alpha = pulse)) } ?: Modifier
        Box(Modifier.fillMaxWidth().then(light).padding(horizontal = 2.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
            Text(
                stringResource(label).uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = Neon.Text,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** Background location can only be requested after precise location was granted. */
private fun fixEnabled(item: ReadinessItem, all: List<ReadinessItem>): Boolean =
    item.id != ReadinessId.BACKGROUND_LOCATION || all.firstOrNull { it.id == ReadinessId.LOCATION_PERMISSION }?.ok == true

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatusCard(state: HomeUiState, onToggle: () -> Unit) {
    val running = state.snapshot.serviceRunning
    NeonPanel(modifier = Modifier.fillMaxWidth(), accent = if (running) Neon.Green else Neon.Line) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RadarPulse(active = running, size = 24.dp)
            Column(Modifier.weight(1f)) {
                val title = stringResource(if (running) R.string.home_running else R.string.home_status_stopped).uppercase()
                val detail = if (!running) "" else " · " +
                    stringResource(R.string.home_scanner_label, stringResource(ServiceNotifications.statusLabelRes(state.snapshot.scanner))) +
                    " · " + stringResource(R.string.home_entries_label, state.snapshot.enabledEntryCount)
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = if (running) Neon.Green else Neon.Red, fontWeight = FontWeight.Bold)) { append(title) }
                        append(detail)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val last = state.snapshot.lastDetection
                Text(
                    stringResource(R.string.home_last_detection_title) + ": " +
                        if (last == null) stringResource(R.string.home_last_detection_none) else {
                            last.label + " · " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(last.wallTimeMillis))
                        },
                    style = MaterialTheme.typography.labelSmall,
                    color = Neon.TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            io.github.tonyispht.devicealert.ui.common.InfoTip(stringResource(R.string.tip_home_status), Modifier.size(24.dp))
            // Without this, Material reserves a 48 dp tall slot around the button and the panel cannot get shorter.
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 32.dp) {
                Button(
                    onClick = onToggle,
                    enabled = running || state.canStart,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp),
                ) { Text(stringResource(if (running) R.string.home_stop_short else R.string.home_start_short).uppercase(), style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}

@Composable
private fun ReadinessRow(item: ReadinessItem, enabledFix: Boolean, onFix: () -> Unit) {
    val (title, text, fix) = readinessText(item.id)
    val status = stringResource(if (item.ok) R.string.home_ok else if (item.required) R.string.home_required else R.string.home_recommended)
    val accent = if (item.required) MaterialTheme.colorScheme.error else Neon.Line
    NeonPanel(modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$title. $status" }, accent = accent) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        status.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.required) MaterialTheme.colorScheme.error else Neon.TextDim,
                    )
                }
                OutlinedButton(onClick = onFix, enabled = enabledFix, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp), modifier = Modifier.height(34.dp)) {
                    Text(fix, style = MaterialTheme.typography.labelMedium)
                }
            }
            Text(text, style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
        }
    }
}

@Composable
private fun readinessText(id: ReadinessId): Triple<String, String, String> = when (id) {
    ReadinessId.WATCH_LIST -> Triple(stringResource(R.string.ready_watch_list_title), stringResource(R.string.ready_watch_list_text), stringResource(R.string.ready_watch_list_fix))
    ReadinessId.BLUETOOTH_SCAN -> Triple(stringResource(R.string.ready_scan_title), stringResource(R.string.ready_scan_text), stringResource(R.string.ready_scan_fix))
    ReadinessId.LOCATION_PERMISSION -> Triple(stringResource(R.string.ready_location_title), stringResource(R.string.ready_location_text), stringResource(R.string.ready_location_fix))
    ReadinessId.BLUETOOTH_ON -> Triple(stringResource(R.string.ready_bluetooth_title), stringResource(R.string.ready_bluetooth_text), stringResource(R.string.ready_bluetooth_fix))
    ReadinessId.LOCATION_SERVICES -> Triple(stringResource(R.string.ready_location_services_title), stringResource(R.string.ready_location_services_text), stringResource(R.string.ready_location_services_fix))
    ReadinessId.BLUETOOTH_CONNECT -> Triple(stringResource(R.string.ready_connect_title), stringResource(R.string.ready_connect_text), stringResource(R.string.ready_connect_fix))
    ReadinessId.NOTIFICATIONS -> Triple(stringResource(R.string.ready_notifications_title), stringResource(R.string.ready_notifications_text), stringResource(R.string.ready_notifications_fix))
    ReadinessId.BACKGROUND_LOCATION -> Triple(stringResource(R.string.ready_background_location_title), stringResource(R.string.ready_background_location_text), stringResource(R.string.ready_background_location_fix))
    ReadinessId.ALARM_VOLUME -> Triple(stringResource(R.string.ready_volume_title), stringResource(R.string.ready_volume_text), stringResource(R.string.ready_volume_fix))
    ReadinessId.DO_NOT_DISTURB -> Triple(stringResource(R.string.ready_dnd_title), stringResource(R.string.ready_dnd_text), stringResource(R.string.ready_dnd_fix))
    ReadinessId.EXACT_ALARM -> Triple(stringResource(R.string.ready_exact_title), stringResource(R.string.ready_exact_text), stringResource(R.string.ready_exact_fix))
    ReadinessId.BATTERY -> Triple(stringResource(R.string.ready_battery_title), stringResource(R.string.ready_battery_text), stringResource(R.string.ready_battery_fix))
}
