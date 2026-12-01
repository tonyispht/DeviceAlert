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
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val seenState by viewModel.seen.collectAsStateWithLifecycle()
    val seenList = seenState
    val names by viewModel.names.collectAsStateWithLifecycle()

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
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text(stringResource(R.string.history_tab_alerts)) })
                    FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text(stringResource(R.string.history_tab_seen)) })
                }
            }
            if (tab == 0) {
                if (list != null && list.isEmpty()) {
                    item { Text(stringResource(R.string.history_empty), style = MaterialTheme.typography.bodyLarge) }
                }
                if (!list.isNullOrEmpty()) {
                    item {
                        OutlinedButton(onClick = { confirmClear = true }) { Text(stringResource(R.string.history_clear)) }
                    }
                }
                items(list ?: emptyList(), key = { it.id }) { d -> HistoryRow(d) { onOpen(d.id) } }
            } else {
                item { Text(stringResource(R.string.seen_note), style = MaterialTheme.typography.bodySmall) }
                if (seenList != null && seenList.isEmpty()) {
                    item { Text(stringResource(R.string.seen_empty), style = MaterialTheme.typography.bodyLarge) }
                }
                if (!seenList.isNullOrEmpty()) {
                    item { OutlinedButton(onClick = viewModel::clearSeen) { Text(stringResource(R.string.seen_clear)) } }
                }
                items(seenList ?: emptyList(), key = { it.address }) { r -> SeenRow(r, names.find(r.address, r.name)?.name) }
            }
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
private fun SeenRow(r: SeenRecord, customName: String?) {
    NeonPanel(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp)) {
            Text(
                customName ?: r.name ?: r.title ?: stringResource(R.string.home_unnamed),
                style = MaterialTheme.typography.titleSmall,
            )
            val type = listOfNotNull(r.title?.takeIf { it != r.name && it != customName }).joinToString()
            Text(
                listOf(r.address, type).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                stringResource(R.string.seen_row, formatTime(r.firstSeenMillis), formatTime(r.lastSeenMillis), r.visits, r.minRssi, r.maxRssi),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
private fun HistoryRow(d: DetectionEntity, onClick: () -> Unit) {
    NeonPanel(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(10.dp)) {
            Text(d.label, style = MaterialTheme.typography.titleMedium)
            val name = d.advertisedName ?: stringResource(R.string.home_unnamed)
            Text(stringResource(R.string.alert_summary, name, d.address, d.rssi, formatTime(d.timeMillis)), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetectionDetailsScreen(viewModel: DetectionDetailsViewModel, onBack: () -> Unit) {
    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            NeonTopBar(
                title = { Text(stringResource(R.string.details_title)) },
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
                    Text(stringResource(R.string.details_address, d.address))
                    Text(stringResource(R.string.details_rssi, d.rssi))
                    Text(stringResource(R.string.details_time, formatTime(d.timeMillis)))
                    Text(stringResource(R.string.details_note), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
