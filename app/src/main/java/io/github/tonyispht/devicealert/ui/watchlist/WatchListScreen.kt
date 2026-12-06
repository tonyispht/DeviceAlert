package io.github.tonyispht.devicealert.ui.watchlist

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.scale
import androidx.compose.material3.Text
import io.github.tonyispht.devicealert.ui.theme.Neon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import io.github.tonyispht.devicealert.ui.common.NeonTopBar
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.MatchType
import io.github.tonyispht.devicealert.core.WatchEntry
import io.github.tonyispht.devicealert.core.WatchListExport

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchListScreen(
    viewModel: WatchListViewModel,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<WatchEntry?>(null) }
    var showImport by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val exportSubject = stringResource(R.string.export_subject)
    val exportChooser = stringResource(R.string.export_button)
    val summary = viewModel.importSummary
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val backupSubject = stringResource(R.string.backup_subject)
    val backupChooser = stringResource(R.string.backup_button)

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            NeonTopBar(
                title = { Text(stringResource(R.string.watchlist_title)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onAdd) { Text(stringResource(R.string.watchlist_add)) }
        },
    ) { padding ->
        val list = entries
        Column(Modifier.fillMaxSize().padding(padding)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = {
                    val text = WatchListExport.format(entries.orEmpty())
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, exportSubject)
                        .putExtra(Intent.EXTRA_TEXT, text)
                    context.startActivity(Intent.createChooser(send, exportChooser))
                },
                enabled = !entries.isNullOrEmpty(),
                modifier = Modifier.weight(1f).height(34.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) { Text(stringResource(R.string.export_button), style = MaterialTheme.typography.labelMedium) }
            OutlinedButton(onClick = { showImport = true }, modifier = Modifier.weight(1f).height(34.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                Text(stringResource(R.string.import_button), style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        val backup = viewModel.backupText()
                        if (backup.length <= io.github.tonyispht.devicealert.ui.common.ShareFile.MAX_INLINE_CHARS) {
                            io.github.tonyispht.devicealert.ui.common.ShareFile.shareText(context, backup, backupSubject, backupChooser)
                        } else {
                            // A big backup (a large collection) is too much for a share intent, so it goes as a file.
                            io.github.tonyispht.devicealert.ui.common.ShareFile.shareFile(context, "devicealert-backup.txt", "text/plain", backup, backupSubject, backupChooser)
                        }
                    }
                },
                modifier = Modifier.weight(1f).height(34.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) { Text(stringResource(R.string.backup_button), style = MaterialTheme.typography.labelMedium) }
        }
        when {
            list == null -> Unit
            list.isEmpty() -> Column(Modifier.padding(24.dp)) {
                Text(stringResource(R.string.watchlist_empty), style = MaterialTheme.typography.bodyLarge)
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp, 4.dp, 12.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                items(list, key = { it.id }) { entry ->
                    EntryCard(
                        entry = entry,
                        onClick = { onEdit(entry.id) },
                        onToggle = { viewModel.setEnabled(entry.id, it) },
                        onDelete = { pendingDelete = entry },
                    )
                }
            }
        }
        }
    }

    if (showImport) {
        ImportDialog(
            onDismiss = { showImport = false },
            onImport = {
                viewModel.import(it)
                showImport = false
            },
        )
    }
    if (summary != null) {
        AlertDialog(
            onDismissRequest = viewModel::clearImportSummary,
            title = { Text(stringResource(R.string.import_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.import_result, summary.entries.size, summary.duplicates, summary.invalid.size))
                    if (viewModel.restoredNames > 0) Text(stringResource(R.string.restore_names, viewModel.restoredNames))
                    if (viewModel.restoredDevices > 0) Text(stringResource(R.string.restore_collection, viewModel.restoredDevices))
                    if (summary.invalid.isNotEmpty()) {
                        Text(stringResource(R.string.import_invalid_lines, summary.invalid.joinToString { it.first.toString() }))
                    }
                }
            },
            confirmButton = { TextButton(onClick = viewModel::clearImportSummary) { Text(stringResource(R.string.action_ok)) } },
        )
    }

    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.watchlist_delete_title)) },
            text = { Text(stringResource(R.string.watchlist_delete_message, entry.label)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(entry.id)
                    pendingDelete = null
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun EntryCard(
    entry: WatchEntry,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    NeonPanel(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(start = 10.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(entry.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val screenOn = if (entry.needsSoftwareMatching) " · " + stringResource(R.string.summary_screen_on_only) else ""
                Text(
                    matchSummary(entry) + " · " + detailSummary(entry) + screenOn,
                    style = MaterialTheme.typography.bodySmall,
                    color = Neon.TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onDelete, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                Text(stringResource(R.string.action_delete), style = MaterialTheme.typography.labelSmall)
            }
            val toggleDescription = stringResource(
                if (entry.enabled) R.string.watchlist_toggle_on else R.string.watchlist_toggle_off,
                entry.label,
            )
            Switch(
                checked = entry.enabled,
                onCheckedChange = onToggle,
                modifier = Modifier.scale(0.8f).semantics { contentDescription = toggleDescription },
            )
        }
    }
}

@Composable
private fun matchSummary(entry: WatchEntry): String = when (entry.matchType) {
    MatchType.MAC -> stringResource(R.string.summary_mac, entry.matchValue)
    MatchType.MAC_PREFIX -> stringResource(R.string.summary_prefix, entry.matchValue)
    MatchType.DEVICE_RULE -> {
        val rule = io.github.tonyispht.devicealert.core.DeviceRule.parse(entry.matchValue)
        if (rule == null) entry.matchValue
        else if (rule.special == io.github.tonyispht.devicealert.core.DeviceRule.COMPANY) "Company id 0x" + rule.value
        else if (rule.special == io.github.tonyispht.devicealert.core.DeviceRule.UUID) "Service " + rule.value
        else if (rule.byCategory) stringResource(R.string.summary_rule_category, io.github.tonyispht.devicealert.core.DeviceCategory.parse(rule.value)?.label ?: rule.value)
        else stringResource(if (rule.byVendor) R.string.summary_rule_vendor else R.string.summary_rule_type, rule.value)
    }
    MatchType.NAME -> {
        val mode = when {
            entry.nameContains && entry.nameIgnoreCase -> R.string.mode_contains_ignore_case
            entry.nameContains -> R.string.mode_contains
            entry.nameIgnoreCase -> R.string.mode_ignore_case
            else -> R.string.mode_exact
        }
        stringResource(R.string.summary_name, entry.matchValue, stringResource(mode))
    }
}

@Composable
private fun detailSummary(entry: WatchEntry): String {
    val cooldown = stringResource(R.string.summary_cooldown, entry.cooldownSeconds)
    val rssi = entry.minRssi?.let { stringResource(R.string.summary_min_rssi, it) }
    return listOfNotNull(cooldown, rssi).joinToString(" · ")
}

@Composable
private fun ImportDialog(onDismiss: () -> Unit, onImport: (String) -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    // A big file (a backup with a large collection) is kept out of the text box, which cannot hold it well.
    var bigFile by remember { mutableStateOf<String?>(null) }
    var fileError by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val loaded = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText().take(MAX_FILE_CHARS) }
            }.getOrNull()
            if (loaded == null) fileError = true else {
                fileError = false
                if (loaded.length > MAX_IMPORT_CHARS) {
                    bigFile = loaded
                    text = ""
                } else {
                    bigFile = null
                    text = loaded
                }
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.import_help), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = bigFile?.let { stringResource(R.string.import_large_file, it.length / 1024) } ?: text,
                    onValueChange = { if (bigFile != null) bigFile = null; text = it },
                    placeholder = { Text(stringResource(R.string.import_hint)) },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (fileError) Text(stringResource(R.string.import_file_error), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { picker.launch(arrayOf("text/*")) }) { Text(stringResource(R.string.import_load_file)) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onImport(bigFile ?: text) }, enabled = bigFile != null || text.isNotBlank()) { Text(stringResource(R.string.import_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Above this a loaded file is not shown in the text box. */
private const val MAX_IMPORT_CHARS = 200_000

/** Most characters read from a file: room for a backup with a very large collection. */
private const val MAX_FILE_CHARS = 40_000_000
