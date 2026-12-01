@file:OptIn(ExperimentalLayoutApi::class)

package io.github.tonyispht.devicealert.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import io.github.tonyispht.devicealert.ui.common.NeonTopBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.LogRedactor
import io.github.tonyispht.devicealert.core.AppSettings
import io.github.tonyispht.devicealert.data.EventLogStore
import io.github.tonyispht.devicealert.data.SettingsRepository
import io.github.tonyispht.devicealert.data.WatchListRepository
import io.github.tonyispht.devicealert.scan.ScanSupport
import io.github.tonyispht.devicealert.service.MonitoringState
import io.github.tonyispht.devicealert.service.ServiceNotifications
import kotlinx.coroutines.flow.first
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    state: MonitoringState,
    eventLog: EventLogStore,
    watchList: WatchListRepository,
    settingsRepository: SettingsRepository,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val s by state.snapshot.collectAsStateWithLifecycle()
    val never = stringResource(R.string.diag_never)
    fun time(millis: Long?) =
        millis?.let { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(it)) } ?: never

    var events by remember { mutableStateOf(eventLog.lines()) }
    var names by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) {
        names = watchList.entries.first().flatMap { listOf(it.label, it.matchValue) }
    }

    val storedSettings by settingsRepository.settings.collectAsStateWithLifecycle(AppSettings())
    val exportTitle = stringResource(R.string.diag_export_title)
    val exportChooser = stringResource(R.string.diag_export)
    val yes = stringResource(R.string.diag_yes)
    val no = stringResource(R.string.diag_no)
    val summary = buildString {
        appendLine(stringResource(R.string.diag_device, Build.MANUFACTURER, Build.VERSION.RELEASE, Build.VERSION.SDK_INT))
        appendLine("Service: " + if (s.serviceRunning) "running" else "not running")
        appendLine("Scanner: ${s.scanner}")
        appendLine("Enabled entries: ${s.enabledEntryCount}")
        appendLine("Scan mode setting: ${storedSettings.scanMode}")
        appendLine("Scan restarts: ${s.scanRestartCount}")
        appendLine("Last scan start: ${time(s.lastScanStartWallMillis)}")
        appendLine("Last scan result: ${time(s.lastResultWallMillis)}")
        appendLine("Last error: ${s.lastError ?: "none"}")
        appendLine("Scan permission: ${if (ScanSupport.hasScanPermission(context)) yes else no}")
        appendLine("Fine location: ${if (ScanSupport.hasFineLocation(context)) yes else no}")
        appendLine("Background location: ${if (hasBackgroundLocation(context)) yes else no}")
        appendLine("Bluetooth on: ${if (ScanSupport.isBluetoothOn(context)) yes else no}")
        appendLine("Location services on: ${if (ScanSupport.isLocationServicesOn(context)) yes else no}")
        appendLine("Notifications: ${if (NotificationManagerCompat.from(context).areNotificationsEnabled()) yes else no}")
        appendLine("Battery exempt: ${if (isBatteryExempt(context)) yes else no}")
        appendLine()
        appendLine("Events:")
        events.forEach { appendLine(it) }
    }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            NeonTopBar(
                title = { Text(stringResource(R.string.diag_title)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val running = stringResource(if (s.serviceRunning) R.string.diag_service_running else R.string.diag_service_stopped)
            Text(stringResource(R.string.diag_service, running))
            Text(stringResource(R.string.diag_scanner, stringResource(ServiceNotifications.statusLabelRes(s.scanner))))
            Text(stringResource(R.string.diag_last_start, time(s.lastScanStartWallMillis)))
            Text(stringResource(R.string.diag_last_result, time(s.lastResultWallMillis)))
            Text(stringResource(R.string.diag_scan_mode, storedSettings.scanMode.name))
            Text(stringResource(R.string.diag_restarts, s.scanRestartCount))
            Text(stringResource(R.string.diag_last_error, s.lastError ?: stringResource(R.string.diag_none)))
            Text(stringResource(R.string.diag_no_results_note), style = MaterialTheme.typography.bodySmall)

            Text(stringResource(R.string.diag_permissions), style = MaterialTheme.typography.titleMedium)
            PermLine(R.string.diag_perm_scan, ScanSupport.hasScanPermission(context))
            PermLine(R.string.diag_perm_location, ScanSupport.hasFineLocation(context))
            PermLine(R.string.diag_perm_bg_location, hasBackgroundLocation(context))
            PermLine(R.string.diag_perm_bluetooth, ScanSupport.isBluetoothOn(context))
            PermLine(R.string.diag_perm_location_services, ScanSupport.isLocationServicesOn(context))
            PermLine(R.string.diag_perm_notifications, NotificationManagerCompat.from(context).areNotificationsEnabled())
            PermLine(R.string.diag_perm_battery, isBatteryExempt(context))

            Text(stringResource(R.string.diag_events), style = MaterialTheme.typography.titleMedium)
            if (events.isEmpty()) {
                Text(stringResource(R.string.diag_events_empty), style = MaterialTheme.typography.bodySmall)
            } else {
                events.takeLast(60).reversed().forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            Text(stringResource(R.string.diag_export_note), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val text = LogRedactor.redact(summary, names)
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, exportTitle)
                        .putExtra(Intent.EXTRA_TEXT, text)
                    context.startActivity(Intent.createChooser(send, exportChooser))
                }) { Text(stringResource(R.string.diag_export)) }
                OutlinedButton(onClick = {
                    eventLog.clear()
                    events = emptyList()
                }) { Text(stringResource(R.string.diag_clear_log)) }
            }
        }
    }
}

@Composable
private fun PermLine(label: Int, ok: Boolean) {
    Text(
        stringResource(R.string.diag_perm_line, stringResource(label), stringResource(if (ok) R.string.diag_yes else R.string.diag_no)),
        style = MaterialTheme.typography.bodyMedium,
    )
}

private fun hasBackgroundLocation(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

private fun isBatteryExempt(context: Context) =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
