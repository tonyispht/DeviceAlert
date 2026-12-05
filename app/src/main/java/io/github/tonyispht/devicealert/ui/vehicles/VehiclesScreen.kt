package io.github.tonyispht.devicealert.ui.vehicles

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.core.VehicleConfidence
import io.github.tonyispht.devicealert.core.VehicleWifi
import io.github.tonyispht.devicealert.core.WifiNetwork
import io.github.tonyispht.devicealert.scan.WifiScanProblem
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.common.NeonTopBar
import io.github.tonyispht.devicealert.ui.common.SectionLabel
import io.github.tonyispht.devicealert.ui.common.SignalBars
import io.github.tonyispht.devicealert.ui.theme.Neon
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehiclesScreen(viewModel: VehiclesViewModel, onBack: () -> Unit, onWatch: (bssid: String, label: String) -> Unit = { _, _ -> }) {
    val context = LocalContext.current
    val networks by viewModel.networks.collectAsStateWithLifecycle()
    val problem by viewModel.problem.collectAsStateWithLifecycle()
    var showAll by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val now by produceState(MonotonicClock.nowMillis()) {
        while (true) {
            delay(1_000)
            value = MonotonicClock.nowMillis()
        }
    }

    // Scan only while this screen is on screen.
    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose { viewModel.stop() }
    }

    val requestLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.onResume()
    }

    fun open(intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    val vehicles = networks.filter { it.match != null }
    val others = networks.filter { it.match == null }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            NeonTopBar(
                title = { Text("CARS") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                actions = { TextButton(onClick = viewModel::clear) { Text("Clear") } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    "Wi-Fi networks nearby that look like they come from vehicles: car hotspots, dash cams and CarPlay / Android Auto adapters. " +
                        "A new scan runs about every 30 seconds while this screen is open. Matches are guesses from the network name and the hardware maker.",
                    style = MaterialTheme.typography.bodySmall, color = Neon.TextDim,
                )
            }
            problem?.let { p ->
                item {
                    NeonPanel(Modifier.fillMaxWidth(), accent = Neon.Red) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                when (p) {
                                    WifiScanProblem.NO_LOCATION_PERMISSION -> "Android only shows nearby Wi-Fi networks to apps with precise location permission. The app does not read or store your location."
                                    WifiScanProblem.LOCATION_OFF -> "Location services are off. Android does not deliver Wi-Fi scan results while they are off."
                                    WifiScanProblem.WIFI_OFF -> "Wi-Fi is off. Turn it on (you do not need to connect to anything), or allow Wi-Fi scanning in Location settings."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            OutlinedButton(onClick = {
                                when (p) {
                                    WifiScanProblem.NO_LOCATION_PERMISSION -> requestLocation.launch(
                                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                                    )
                                    WifiScanProblem.LOCATION_OFF -> open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                    WifiScanProblem.WIFI_OFF -> open(Intent(Settings.Panel.ACTION_WIFI))
                                }
                            }) {
                                Text(
                                    when (p) {
                                        WifiScanProblem.NO_LOCATION_PERMISSION -> "Allow location"
                                        WifiScanProblem.LOCATION_OFF -> "Open location settings"
                                        WifiScanProblem.WIFI_OFF -> "Turn on Wi-Fi"
                                    },
                                )
                            }
                        }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = !showAll, onClick = { showAll = false }, label = { Text("Vehicles (${vehicles.size})") })
                    FilterChip(selected = showAll, onClick = { showAll = true }, label = { Text("All networks (${networks.size})") })
                }
            }
            item { SectionLabel(if (showAll) "Vehicles" else "Vehicles nearby", trailing = if (vehicles.isEmpty()) null else "${vehicles.size}") }
            if (vehicles.isEmpty()) {
                item {
                    Text(
                        if (networks.isEmpty()) "Scanning… no Wi-Fi networks heard yet." else "No vehicle networks heard yet. ${networks.size} other networks nearby.",
                        color = Neon.TextDim, style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            items(vehicles, key = { "v-" + it.bssid }) { n ->
                NetworkRow(n, now, expanded == n.bssid, onWatch) { expanded = if (expanded == n.bssid) null else n.bssid }
            }
            if (showAll && others.isNotEmpty()) {
                item { SectionLabel("Other networks", trailing = "${others.size}") }
                items(others, key = { "o-" + it.bssid }) { n ->
                    NetworkRow(n, now, expanded == n.bssid, onWatch) { expanded = if (expanded == n.bssid) null else n.bssid }
                }
            }
        }
    }
}

@Composable
private fun NetworkRow(n: WifiNetwork, now: Long, expanded: Boolean, onWatch: (String, String) -> Unit, onClick: () -> Unit) {
    val m = n.match
    val accent = when (m?.confidence) {
        VehicleConfidence.STRONG -> Neon.Magenta
        VehicleConfidence.LIKELY -> Neon.Green
        VehicleConfidence.POSSIBLE -> Neon.Cyan
        null -> Neon.Line
    }
    NeonPanel(Modifier.fillMaxWidth().clickable(onClick = onClick), accent = accent) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    n.ssid.ifEmpty { "(hidden network)" },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (m != null) Neon.Green else Neon.Text,
                    modifier = Modifier.weight(1f),
                )
                Text("${n.rssi} dBm ", style = MaterialTheme.typography.labelSmall, color = Neon.TextDim)
                SignalBars(n.rssi)
            }
            if (m != null) {
                Text(VehicleWifi.title(m) + " · " + m.confidence.label, style = MaterialTheme.typography.bodyMedium, color = accent)
            }
            val seen = ((now - n.lastSeenMillis) / 1_000).coerceAtLeast(0)
            Text(
                listOfNotNull(VehicleWifi.band(n.frequencyMhz), n.vendor, if (seen < 5) "now" else "${seen}s ago").joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = Neon.TextDim,
            )
            if (expanded) {
                Text("Address (BSSID): ${n.bssid}", style = MaterialTheme.typography.bodySmall)
                Text("Strongest signal: ${n.bestRssi} dBm · first heard ${((now - n.firstSeenMillis) / 60_000).coerceAtLeast(0)} min ago", style = MaterialTheme.typography.bodySmall)
                if (m != null) Text("Why: " + m.reason, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = {
                    onWatch(n.bssid, n.ssid.ifEmpty { m?.let { VehicleWifi.title(it) } ?: "Wi-Fi ${n.bssid}" })
                }) { Text(if (m != null) "Watch this car" else "Watch this network") }
                Text(
                    "Adds it to the watch list by address. While monitoring runs it alerts when this network is heard again after being away about 35 minutes. With the screen off Android allows only about one Wi-Fi scan every 30 minutes, so the alert can come late.",
                    style = MaterialTheme.typography.bodySmall, color = Neon.TextDim,
                )
            }
        }
    }
}
