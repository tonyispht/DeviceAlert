package io.github.tonyispht.devicealert.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.service.MonitoringState
import io.github.tonyispht.devicealert.service.ServiceNotifications
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(state: MonitoringState, onBack: () -> Unit) {
    val s by state.snapshot.collectAsStateWithLifecycle()
    val never = stringResource(R.string.diag_never)
    fun time(millis: Long?) =
        millis?.let { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(it)) } ?: never

    Scaffold(
        topBar = {
            TopAppBar(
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
            Text(stringResource(R.string.diag_restarts, s.scanRestartCount))
            Text(stringResource(R.string.diag_last_error, s.lastError ?: stringResource(R.string.diag_none)))
            Text(stringResource(R.string.diag_no_results_note), style = MaterialTheme.typography.bodySmall)
        }
    }
}
