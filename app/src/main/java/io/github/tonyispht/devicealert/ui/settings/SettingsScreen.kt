package io.github.tonyispht.devicealert.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.ScanModeSetting

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenDiagnostics: () -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.settings_scan_mode_title), style = MaterialTheme.typography.titleMedium)
            Column(Modifier.selectableGroup()) {
                ScanModeOption(ScanModeSetting.LOW_LATENCY, R.string.settings_scan_mode_low_latency, settings.scanMode, viewModel::setScanMode)
                ScanModeOption(ScanModeSetting.BALANCED, R.string.settings_scan_mode_balanced, settings.scanMode, viewModel::setScanMode)
                ScanModeOption(ScanModeSetting.LOW_POWER, R.string.settings_scan_mode_low_power, settings.scanMode, viewModel::setScanMode)
            }

            Text(stringResource(R.string.settings_gone_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.settings_gone_text), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = viewModel.goneInput ?: settings.goneSeconds.toString(),
                onValueChange = viewModel::editGone,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = viewModel.goneError,
                supportingText = if (viewModel.goneError) {
                    { Text(stringResource(R.string.settings_gone_error)) }
                } else null,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(onClick = viewModel::applyGone, enabled = viewModel.goneInput != null) {
                Text(stringResource(R.string.settings_apply))
            }

            OutlinedButton(onClick = onOpenDiagnostics) { Text(stringResource(R.string.settings_open_diagnostics)) }

            Text(stringResource(R.string.settings_limits_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.settings_limits_text), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ScanModeOption(
    mode: ScanModeSetting,
    label: Int,
    selected: ScanModeSetting,
    onSelect: (ScanModeSetting) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = mode == selected, onClick = { onSelect(mode) }, role = Role.RadioButton)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = mode == selected, onClick = null)
        Text(stringResource(label), modifier = Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
    }
}
