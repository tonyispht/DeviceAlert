package io.github.tonyispht.devicealert.ui.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import io.github.tonyispht.devicealert.ui.common.NeonTopBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.AlertAction
import io.github.tonyispht.devicealert.core.AlertActionPlan
import io.github.tonyispht.devicealert.core.AlertKind
import io.github.tonyispht.devicealert.core.MacAddress
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.tonyispht.devicealert.core.SeenRecord
import io.github.tonyispht.devicealert.data.DetectionEntity
import java.text.DateFormat
import java.util.Date

private fun formatTime(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(millis))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(viewModel: HistoryViewModel, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            NeonTopBar(
                title = { Text(stringResource(R.string.history_title)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        val list = entries
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (list != null && list.isEmpty()) {
                item { Text(stringResource(R.string.history_empty), style = MaterialTheme.typography.bodyLarge) }
            }
            if (!list.isNullOrEmpty()) {
                item {
                    OutlinedButton(onClick = { confirmClear = true }) { Text(stringResource(R.string.history_clear)) }
                }
            }
            items(list ?: emptyList(), key = { it.id }) { d -> HistoryRow(d) { onOpen(d.id) } }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.history_clear_title)) },
            text = { Text(stringResource(R.string.history_clear_message)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clear()
                    confirmClear = false
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun HistoryRow(d: DetectionEntity, onClick: () -> Unit) {
    NeonPanel(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(10.dp)) {
            Text(d.label, style = MaterialTheme.typography.titleMedium)
            val kind = AlertKind.parse(d.kind)
            if (kind != AlertKind.WATCH) Text(kind.title, style = MaterialTheme.typography.labelSmall)
            val name = d.advertisedName ?: stringResource(R.string.home_unnamed)
            Text(stringResource(R.string.alert_summary, name, d.address, d.rssi, formatTime(d.timeMillis)), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetectionDetailsScreen(
    viewModel: DetectionDetailsViewModel,
    onBack: () -> Unit,
    onAction: (DetectionEntity, AlertAction) -> Unit,
    onSnooze: (DetectionEntity) -> Unit,
    onShowMap: (String) -> Unit,
) {
    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            NeonTopBar(
                title = { Text("Why did this alert?") },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val d = viewModel.detection
            when {
                !viewModel.loaded -> Unit
                d == null -> Text(stringResource(R.string.details_not_found))
                else -> {
                    Text(stringResource(R.string.details_label, d.label), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.details_name, d.advertisedName ?: stringResource(R.string.home_unnamed)))
                    d.keyList().filter { MacAddress.normalize(it) != null }.forEach { Text(stringResource(R.string.details_address, it)) }
                    Text(stringResource(R.string.details_rssi, d.rssi))
                    Text(stringResource(R.string.details_time, formatTime(d.timeMillis)))
                    Text(stringResource(R.string.details_note), style = MaterialTheme.typography.bodySmall)
                    val kind = AlertKind.parse(d.kind)
                    Text(kind.title.uppercase(), style = MaterialTheme.typography.labelMedium)
                    val why = d.whyList()
                    if (why.isEmpty()) Text("No reasons were stored for this older alert.", style = MaterialTheme.typography.bodySmall)
                    why.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                    AlertActionPlan.forDetails(kind, d.entryId, d.keyList()).forEach { action ->
                        OutlinedButton(onClick = { onAction(d, action) }, modifier = Modifier.fillMaxWidth()) { Text(action.label) }
                    }
                    d.keyList().firstNotNullOfOrNull { MacAddress.normalize(it) }?.let { mac ->
                        OutlinedButton(onClick = { onShowMap(mac) }, modifier = Modifier.fillMaxWidth()) { Text("Show on map") }
                    }
                    if (kind != AlertKind.CLUSTER_QUIET) {
                        OutlinedButton(onClick = { onSnooze(d) }, modifier = Modifier.fillMaxWidth()) { Text("Snooze this") }
                    }
                    viewModel.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}
