package io.github.tonyispht.devicealert.ui.home

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Card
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

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.home_title), style = MaterialTheme.typography.headlineLarge)

            StatusCard(state)

            if (state.snapshot.serviceRunning) {
                Button(onClick = viewModel::stop, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.home_stop))
                }
            } else {
                Button(
                    onClick = viewModel::start,
                    enabled = state.canStart,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.home_start)) }
                if (!state.canStart) {
                    Text(stringResource(R.string.home_start_blocked), style = MaterialTheme.typography.bodyMedium)
                }
                if (state.settings.monitoringDesired) {
                    Text(stringResource(R.string.home_was_running), style = MaterialTheme.typography.bodyMedium)
                }
                if (state.startFailed) {
                    Text(
                        stringResource(R.string.home_start_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            DetectedCard(state)

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenWatchList) { Text(stringResource(R.string.home_open_watchlist)) }
                OutlinedButton(onClick = onOpenNearby) { Text(stringResource(R.string.home_open_scan_nearby)) }
                OutlinedButton(onClick = onOpenHistory) { Text(stringResource(R.string.home_open_history)) }
                OutlinedButton(onClick = onOpenSettings) { Text(stringResource(R.string.home_open_settings)) }
            }

            state.updateVersion?.let { v ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.update_available, v), style = MaterialTheme.typography.titleSmall)
                        OutlinedButton(onClick = onOpenUpdates) { Text(stringResource(R.string.update_view)) }
                    }
                }
            }

            if (state.hardwareFilterCount > ScanPlanner.FILTER_WARNING_THRESHOLD) {
                Text(
                    stringResource(R.string.home_filter_warning, state.hardwareFilterCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            // Items that are OK are hidden; only what still needs attention is listed.
            val pending = state.readiness.filter { !it.ok }
            if (pending.isEmpty()) {
                Text(stringResource(R.string.home_checklist_all_ok), style = MaterialTheme.typography.titleMedium)
            } else {
                Text(stringResource(R.string.home_checklist_title), style = MaterialTheme.typography.titleMedium)
                pending.forEach { item -> ReadinessRow(item, enabledFix = fixEnabled(item, state.readiness)) { fix(item.id) } }
            }
            TextButton(onClick = {
                openSettings(Intent(Intent.ACTION_VIEW, Uri.parse("https://dontkillmyapp.com")))
            }) { Text(stringResource(R.string.home_battery_help)) }

            Text(stringResource(R.string.home_limits_note), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Background location can only be requested after precise location was granted. */
private fun fixEnabled(item: ReadinessItem, all: List<ReadinessItem>): Boolean =
    item.id != ReadinessId.BACKGROUND_LOCATION || all.firstOrNull { it.id == ReadinessId.LOCATION_PERMISSION }?.ok == true

@Composable
private fun StatusCard(state: HomeUiState) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.home_status_label), style = MaterialTheme.typography.labelLarge)
            Text(
                stringResource(if (state.snapshot.serviceRunning) R.string.home_running else R.string.home_status_stopped),
                style = MaterialTheme.typography.titleLarge,
            )
            if (state.snapshot.serviceRunning) {
                Text(
                    stringResource(
                        R.string.home_scanner_label,
                        stringResource(ServiceNotifications.statusLabelRes(state.snapshot.scanner)),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    stringResource(R.string.home_entries_label, state.snapshot.enabledEntryCount),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun DetectedCard(state: HomeUiState) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.home_detected_title), style = MaterialTheme.typography.titleMedium)
            if (state.snapshot.devices.isEmpty()) {
                Text(stringResource(R.string.home_detected_none), style = MaterialTheme.typography.bodyMedium)
            }
            state.snapshot.devices.forEach { d ->
                val name = d.advertisedName ?: stringResource(R.string.home_unnamed)
                Text(
                    stringResource(R.string.home_device_line, d.label, name),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    stringResource(R.string.home_device_detail, d.address, d.rssi),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(stringResource(R.string.home_last_detection_title), style = MaterialTheme.typography.titleMedium)
            val last = state.snapshot.lastDetection
            if (last == null) {
                Text(stringResource(R.string.home_last_detection_none), style = MaterialTheme.typography.bodyMedium)
            } else {
                val name = last.advertisedName ?: stringResource(R.string.home_unnamed)
                Text(stringResource(R.string.home_device_line, last.label, name), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.home_device_detail, last.address, last.rssi) + " · " +
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(last.wallTimeMillis)),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun ReadinessRow(item: ReadinessItem, enabledFix: Boolean, onFix: () -> Unit) {
    val (title, text, fix) = readinessText(item.id)
    val status = stringResource(if (item.ok) R.string.home_ok else if (item.required) R.string.home_required else R.string.home_recommended)
    Card(modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$title. $status" }) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(
                    status,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (item.ok) MaterialTheme.colorScheme.primary else if (item.required) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!item.ok) {
                Text(text, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = onFix, enabled = enabledFix) { Text(fix) }
            }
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
