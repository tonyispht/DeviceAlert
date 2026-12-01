package io.github.tonyispht.devicealert.ui.nearby

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.DeviceMatcher
import io.github.tonyispht.devicealert.core.GeigerModel
import io.github.tonyispht.devicealert.core.MatchType
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.core.NearbySortMode
import io.github.tonyispht.devicealert.core.Observation
import io.github.tonyispht.devicealert.core.WatchEntry
import io.github.tonyispht.devicealert.scan.NearbyDevice
import io.github.tonyispht.devicealert.scan.NearbyStatus
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.common.NeonTopBar
import io.github.tonyispht.devicealert.ui.common.SignalBars
import io.github.tonyispht.devicealert.ui.common.heatColor
import io.github.tonyispht.devicealert.ui.theme.Neon
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NearbyScreen(
    viewModel: NearbyViewModel,
    onBack: () -> Unit,
    onPick: (MatchType, String, String) -> Unit,
) {
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()
    val hideUnnamed by viewModel.hideUnnamed.collectAsStateWithLifecycle()
    val paused by viewModel.paused.collectAsStateWithLifecycle()
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    var picked by remember { mutableStateOf<NearbyDevice?>(null) }
    var locating by remember { mutableStateOf<NearbyDevice?>(null) }
    var removing by remember { mutableStateOf<WatchEntry?>(null) }
    val now by produceState(MonotonicClock.nowMillis()) {
        while (true) {
            delay(1_000)
            value = MonotonicClock.nowMillis()
        }
    }

    // Scan only while this screen is visible. Locate mode uses the same scan.
    LifecycleResumeEffect(Unit) {
        viewModel.start()
        onPauseOrDispose { viewModel.stop() }
    }

    val target = locating
    if (target != null) {
        BackHandler { locating = null }
        LocateScreen(viewModel = viewModel, target = target, onClose = { locating = null })
    } else {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                NeonTopBar(
                    title = { Text(stringResource(R.string.nearby_title)) },
                    navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) } },
                )
            },
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(statusText(status)),
                                style = MaterialTheme.typography.bodySmall,
                                color = Neon.TextDim,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                stringResource(R.string.nearby_found, devices.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = Neon.Cyan,
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = sortMode == NearbySortMode.SIGNAL,
                                onClick = { viewModel.setSortMode(NearbySortMode.SIGNAL) },
                                label = { Text(stringResource(R.string.nearby_sort_signal)) },
                            )
                            FilterChip(
                                selected = sortMode == NearbySortMode.NEWEST,
                                onClick = { viewModel.setSortMode(NearbySortMode.NEWEST) },
                                label = { Text(stringResource(R.string.nearby_sort_newest)) },
                            )
                            FilterChip(
                                selected = sortMode == NearbySortMode.NAME,
                                onClick = { viewModel.setSortMode(NearbySortMode.NAME) },
                                label = { Text(stringResource(R.string.nearby_sort_name)) },
                            )
                            FilterChip(
                                selected = hideUnnamed,
                                onClick = { viewModel.setHideUnnamed(!hideUnnamed) },
                                label = { Text(stringResource(R.string.nearby_hide_unnamed)) },
                            )
                            FilterChip(
                                selected = paused,
                                onClick = { viewModel.setPaused(!paused) },
                                label = { Text(stringResource(R.string.nearby_pause)) },
                            )
                            OutlinedButton(
                                onClick = viewModel::rescan,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier.height(32.dp),
                            ) { Text(stringResource(R.string.nearby_rescan), style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                }
                if (devices.isEmpty()) {
                    item { Text(stringResource(R.string.nearby_empty), style = MaterialTheme.typography.bodySmall) }
                }
                items(devices, key = { it.address }) { device ->
                    val watched = matchesFor(device, entries).isNotEmpty()
                    DeviceRow(device, watched, now) { picked = device }
                }
            }
        }
    }

    picked?.let { start ->
        val live by remember(start.address) { viewModel.live(start.address) }.collectAsStateWithLifecycle(initialValue = start)
        val device = live ?: start
        ModalBottomSheet(
            onDismissRequest = { picked = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Neon.Panel,
            contentColor = Neon.Text,
        ) {
            DeviceSheet(
                device = device,
                inRange = live != null,
                matches = matchesFor(device, entries),
                now = now,
                onLocate = { picked = null; locating = device },
                onAddAddress = { picked = null; onPick(MatchType.MAC, device.address, device.name ?: "") },
                onAddName = { name -> picked = null; onPick(MatchType.NAME, name, name) },
                onRemove = { removing = it },
            )
        }
    }

    removing?.let { entry ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.nearby_remove_title, entry.label)) },
            text = { Text(stringResource(R.string.nearby_remove_text), style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                TextButton(onClick = { viewModel.removeEntry(entry.id); removing = null }) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

private fun matchesFor(device: NearbyDevice, entries: List<WatchEntry>): List<WatchEntry> =
    DeviceMatcher.matchingEntries(
        entries,
        Observation(address = device.address, scanRecordName = device.name, cachedName = null, rssi = device.rssi),
    )

private fun ago(now: Long, then: Long): String {
    val s = ((now - then) / 1000).coerceAtLeast(0)
    return when {
        s < 2 -> "now"
        s < 60 -> "${s}s ago"
        else -> "${s / 60}m ago"
    }
}

@Composable
private fun DeviceRow(device: NearbyDevice, watched: Boolean, now: Long, onClick: () -> Unit) {
    val strength = GeigerModel.strength(device.rssi.toDouble())
    val heat = heatColor(strength)
    NeonPanel(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        accent = if (watched) Neon.Magenta else Neon.Cyan,
    ) {
        Row(
            Modifier.padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SignalBars(device.rssi)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        device.name ?: stringResource(R.string.nearby_device_unnamed),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (watched) {
                        Text(stringResource(R.string.nearby_watched), style = MaterialTheme.typography.labelSmall, color = Neon.Magenta)
                    }
                }
                Text(
                    device.address + " · " + ago(now, device.lastSeenMillis),
                    style = MaterialTheme.typography.bodySmall,
                    color = Neon.TextDim,
                    maxLines = 1,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${device.rssi}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = heat)
                Text("dBm", style = MaterialTheme.typography.labelSmall, color = Neon.TextDim)
            }
        }
        // Strength meter along the bottom of the row.
        Canvas(Modifier.fillMaxWidth().height(3.dp)) {
            drawRect(Neon.Line.copy(alpha = 0.35f))
            drawRect(heat, size = Size(size.width * strength, size.height), topLeft = Offset.Zero)
        }
    }
}

@Composable
private fun DeviceSheet(
    device: NearbyDevice,
    inRange: Boolean,
    matches: List<WatchEntry>,
    now: Long,
    onLocate: () -> Unit,
    onAddAddress: () -> Unit,
    onAddName: (String) -> Unit,
    onRemove: (WatchEntry) -> Unit,
) {
    val strength = GeigerModel.strength(device.rssi.toDouble())
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            device.name ?: stringResource(R.string.nearby_device_unnamed),
            style = MaterialTheme.typography.titleLarge,
            color = Neon.Green,
            fontWeight = FontWeight.Bold,
        )
        Text(device.address, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SignalBars(device.rssi)
            Text("${device.rssi} dBm", style = MaterialTheme.typography.titleMedium, color = heatColor(strength))
            Text(stringResource(heatLabel(GeigerModel.heat(strength))), style = MaterialTheme.typography.labelMedium, color = Neon.TextDim)
        }
        Canvas(Modifier.fillMaxWidth().height(5.dp)) {
            drawRect(Neon.Line.copy(alpha = 0.35f))
            drawRect(heatColor(strength), size = Size(size.width * strength, size.height))
        }
        Text(
            if (inRange) {
                stringResource(R.string.nearby_sheet_times, ago(now, device.firstSeenMillis), ago(now, device.lastSeenMillis))
            } else {
                stringResource(R.string.nearby_sheet_gone, ago(now, device.lastSeenMillis))
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (inRange) Neon.TextDim else MaterialTheme.colorScheme.error,
        )
        Text(stringResource(R.string.nearby_sheet_distance_note), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)

        Button(onClick = onLocate, enabled = inRange, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.nearby_sheet_locate).uppercase())
        }

        if (matches.isEmpty()) {
            Text(stringResource(R.string.nearby_sheet_not_watched), style = MaterialTheme.typography.titleSmall)
            OutlinedButton(onClick = onAddAddress, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.nearby_pick_by_address))
            }
            Text(stringResource(R.string.nearby_pick_address_warning), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
            val name = device.name
            if (name != null) {
                OutlinedButton(onClick = { onAddName(name) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.nearby_pick_by_name))
                }
                Text(stringResource(R.string.nearby_pick_name_warning), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
            }
        } else {
            Text(stringResource(R.string.nearby_sheet_watched), style = MaterialTheme.typography.titleSmall, color = Neon.Magenta)
            matches.forEach { entry ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(entry.label + " · " + entry.matchValue, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 2)
                    OutlinedButton(onClick = { onRemove(entry) }) { Text(stringResource(R.string.nearby_sheet_remove)) }
                }
            }
        }
    }
}

internal fun heatLabel(heat: Int): Int = when (heat) {
    4 -> R.string.locate_heat_4
    3 -> R.string.locate_heat_3
    2 -> R.string.locate_heat_2
    1 -> R.string.locate_heat_1
    else -> R.string.locate_heat_0
}

private fun statusText(status: NearbyStatus): Int = when (status) {
    NearbyStatus.IDLE -> R.string.nearby_status_idle
    NearbyStatus.SCANNING -> R.string.nearby_status_scanning
    NearbyStatus.PERMISSION_MISSING -> R.string.nearby_status_permission
    NearbyStatus.BLUETOOTH_OFF -> R.string.nearby_status_bluetooth
    NearbyStatus.LOCATION_OFF -> R.string.nearby_status_location
    NearbyStatus.RATE_LIMITED -> R.string.nearby_status_rate
    NearbyStatus.FAILED -> R.string.nearby_status_failed
}
