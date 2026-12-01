package io.github.tonyispht.devicealert.ui.home

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import io.github.tonyispht.devicealert.ui.common.LiveBadge
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.common.PulseDot
import io.github.tonyispht.devicealert.ui.common.RadarPulse
import io.github.tonyispht.devicealert.ui.common.SectionLabel
import io.github.tonyispht.devicealert.ui.common.SignalBars
import io.github.tonyispht.devicealert.ui.theme.Neon
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.ReadinessId
import io.github.tonyispht.devicealert.core.ReadinessItem
import io.github.tonyispht.devicealert.core.ScanPlanner
import io.github.tonyispht.devicealert.service.ServiceNotifications
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenWatchList: () -> Unit,
    onOpenNearby: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUpdates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LifecycleResumeEffect(Unit) {
        viewModel.refreshReadiness()
        onPauseOrDispose { }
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

    Surface(modifier = modifier.fillMaxSize(), color = Color.Transparent) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "> " + stringResource(R.string.home_title).uppercase(),
                    style = MaterialTheme.typography.headlineSmall,
                    color = Neon.Green,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                LiveBadge()
            }

            StatusCard(state)

            if (state.snapshot.serviceRunning) {
                Button(onClick = viewModel::stop, modifier = Modifier.fillMaxWidth().height(46.dp)) {
                    Text(stringResource(R.string.home_stop).uppercase())
                }
            } else {
                Button(
                    onClick = viewModel::start,
                    enabled = state.canStart,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) { Text(stringResource(R.string.home_start).uppercase()) }
                if (!state.canStart) {
                    Text(stringResource(R.string.home_start_blocked), style = MaterialTheme.typography.bodySmall)
                }
                if (state.settings.monitoringDesired) {
                    Text(stringResource(R.string.home_was_running), style = MaterialTheme.typography.bodySmall)
                }
                if (state.startFailed) {
                    Text(
                        stringResource(R.string.home_start_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            state.updateVersion?.let { v ->
                NeonPanel(modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenUpdates), accent = Neon.Magenta) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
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

            DetectedCard(state)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                NavTile(R.string.home_open_watchlist, onOpenWatchList, Modifier.weight(1f))
                NavTile(R.string.home_open_scan_nearby, onOpenNearby, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                NavTile(R.string.home_open_history, onOpenHistory, Modifier.weight(1f))
                NavTile(R.string.home_open_settings, onOpenSettings, Modifier.weight(1f))
            }

            if (state.hardwareFilterCount > ScanPlanner.FILTER_WARNING_THRESHOLD) {
                Text(
                    stringResource(R.string.home_filter_warning, state.hardwareFilterCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            // Items that are OK are hidden; only what still needs attention is listed.
            val pending = state.readiness.filter { !it.ok }
            if (pending.isEmpty()) {
                SectionLabel(stringResource(R.string.home_checklist_all_ok))
            } else {
                SectionLabel(stringResource(R.string.home_checklist_title), "${pending.size}")
                pending.forEach { item -> ReadinessRow(item, enabledFix = fixEnabled(item, state.readiness)) { fix(item.id) } }
            }
            TextButton(onClick = {
                openSettings(Intent(Intent.ACTION_VIEW, Uri.parse("https://dontkillmyapp.com")))
            }) { Text(stringResource(R.string.home_battery_help), style = MaterialTheme.typography.labelMedium) }

            Text(stringResource(R.string.home_limits_note), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
        }
    }
}

@Composable
private fun NavTile(label: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    NeonPanel(modifier = modifier.clickable(onClick = onClick), accent = Neon.Cyan) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("» ", color = Neon.Cyan, style = MaterialTheme.typography.titleSmall)
            Text(stringResource(label).uppercase(), style = MaterialTheme.typography.labelLarge, color = Neon.Text)
        }
    }
}

/** Background location can only be requested after precise location was granted. */
private fun fixEnabled(item: ReadinessItem, all: List<ReadinessItem>): Boolean =
    item.id != ReadinessId.BACKGROUND_LOCATION || all.firstOrNull { it.id == ReadinessId.LOCATION_PERMISSION }?.ok == true

@Composable
private fun StatusCard(state: HomeUiState) {
    val running = state.snapshot.serviceRunning
    NeonPanel(modifier = Modifier.fillMaxWidth(), accent = if (running) Neon.Green else Neon.Line) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RadarPulse(active = running, size = 76.dp)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.home_status_label).uppercase(), style = MaterialTheme.typography.labelSmall, color = Neon.TextDim)
                Text(
                    stringResource(if (running) R.string.home_running else R.string.home_status_stopped).uppercase(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (running) Neon.Green else Neon.Red,
                )
                if (running) {
                    Text(
                        stringResource(
                            R.string.home_scanner_label,
                            stringResource(ServiceNotifications.statusLabelRes(state.snapshot.scanner)),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        stringResource(R.string.home_entries_label, state.snapshot.enabledEntryCount),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetectedCard(state: HomeUiState) {
    val devices = state.snapshot.devices
    NeonPanel(modifier = Modifier.fillMaxWidth(), accent = if (devices.isEmpty()) Neon.Line else Neon.Green) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionLabel(stringResource(R.string.home_detected_title), "${devices.size}")
            if (devices.isEmpty()) {
                Text(stringResource(R.string.home_detected_none), style = MaterialTheme.typography.bodySmall)
            }
            devices.forEach { d ->
                val name = d.advertisedName ?: stringResource(R.string.home_unnamed)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SignalBars(d.rssi)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.home_device_line, d.label, name), style = MaterialTheme.typography.bodyMedium)
                        Text(stringResource(R.string.home_device_detail, d.address, d.rssi), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
                    }
                }
            }
            val last = state.snapshot.lastDetection
            SectionLabel(stringResource(R.string.home_last_detection_title))
            if (last == null) {
                Text(stringResource(R.string.home_last_detection_none), style = MaterialTheme.typography.bodySmall)
            } else {
                val name = last.advertisedName ?: stringResource(R.string.home_unnamed)
                Text(stringResource(R.string.home_device_line, last.label, name), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.home_device_detail, last.address, last.rssi) + " · " +
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(last.wallTimeMillis)),
                    style = MaterialTheme.typography.bodySmall,
                    color = Neon.TextDim,
                )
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
