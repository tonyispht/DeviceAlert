@file:OptIn(ExperimentalLayoutApi::class)

package io.github.tonyispht.devicealert.ui.watchlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import io.github.tonyispht.devicealert.ui.common.NeonTopBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.MatchType
import io.github.tonyispht.devicealert.core.ValidationError
import io.github.tonyispht.devicealert.ui.common.SoundChooser

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchEntryFormScreen(
    viewModel: WatchEntryFormViewModel,
    isEdit: Boolean,
    onClose: () -> Unit,
) {
    LaunchedEffect(viewModel.saved) { if (viewModel.saved) onClose() }

    val form = viewModel.form
    val errors = form.errors

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            NeonTopBar(
                title = {
                    Text(stringResource(if (isEdit) R.string.form_title_edit else R.string.form_title_add))
                },
                navigationIcon = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_cancel)) } },
            )
        },
    ) { padding ->
        if (viewModel.notFound) {
            Column(Modifier.padding(padding).padding(24.dp)) {
                Text(stringResource(R.string.form_not_found))
            }
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = form.label,
                onValueChange = { v -> viewModel.update { it.copy(label = v) } },
                label = { Text(stringResource(R.string.form_label)) },
                singleLine = true,
                isError = ValidationError.LABEL_EMPTY in errors,
                supportingText = errorText(errors, ValidationError.LABEL_EMPTY to R.string.error_label_empty),
                modifier = Modifier.fillMaxWidth(),
            )

            val isRule = form.matchType == MatchType.DEVICE_RULE
            if (isRule) {
                val rule = io.github.tonyispht.devicealert.core.DeviceRule.parse(form.matchValue)
                Text(stringResource(R.string.form_rule_title), style = MaterialTheme.typography.labelLarge)
                Text(if (rule?.byCategory == true) (io.github.tonyispht.devicealert.core.DeviceCategory.parse(rule.value)?.label ?: rule.value) else (rule?.value ?: form.matchValue), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.form_rule_text), style = MaterialTheme.typography.bodySmall)
                if (rule?.companyId != null) {
                    Text(stringResource(R.string.form_rule_screen_off), style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(
                        stringResource(R.string.warning_screen_on_only),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            } else {
                Text(stringResource(R.string.form_match_type), style = MaterialTheme.typography.labelLarge)
            }
            if (!isRule) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = form.matchType == MatchType.MAC,
                    onClick = { viewModel.update { it.copy(matchType = MatchType.MAC) } },
                    label = { Text(stringResource(R.string.form_type_mac)) },
                )
                FilterChip(
                    selected = form.matchType == MatchType.MAC_PREFIX,
                    onClick = { viewModel.update { it.copy(matchType = MatchType.MAC_PREFIX) } },
                    label = { Text(stringResource(R.string.form_type_prefix)) },
                )
                FilterChip(
                    selected = form.matchType == MatchType.NAME,
                    onClick = { viewModel.update { it.copy(matchType = MatchType.NAME) } },
                    label = { Text(stringResource(R.string.form_type_name)) },
                )
            }

            val isMac = form.matchType == MatchType.MAC
            val isPrefix = form.matchType == MatchType.MAC_PREFIX
            val isAddress = isMac || isPrefix
            if (!isRule) OutlinedTextField(
                value = form.matchValue,
                onValueChange = { v -> viewModel.update { it.copy(matchValue = v) } },
                label = {
                    Text(stringResource(if (isPrefix) R.string.form_value_prefix else if (isMac) R.string.form_value_mac else R.string.form_value_name))
                },
                placeholder = { if (isPrefix) Text("CC:61:E5") else if (isMac) Text("AA:BB:CC:DD:EE:FF") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = if (isAddress) KeyboardCapitalization.Characters else KeyboardCapitalization.None,
                ),
                isError = errors.any {
                    it == ValidationError.VALUE_EMPTY || it == ValidationError.MAC_INVALID ||
                        it == ValidationError.MAC_DUPLICATE || it == ValidationError.NAME_DUPLICATE ||
                        it == ValidationError.PREFIX_INVALID || it == ValidationError.PREFIX_DUPLICATE
                },
                supportingText = errorText(
                    errors,
                    ValidationError.VALUE_EMPTY to R.string.error_value_empty,
                    ValidationError.MAC_INVALID to R.string.error_mac_invalid,
                    ValidationError.MAC_DUPLICATE to R.string.error_mac_duplicate,
                    ValidationError.NAME_DUPLICATE to R.string.error_name_duplicate,
                    ValidationError.PREFIX_INVALID to R.string.error_prefix_invalid,
                    ValidationError.PREFIX_DUPLICATE to R.string.error_prefix_duplicate,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            if (isPrefix) {
                Text(stringResource(R.string.form_prefix_note), style = MaterialTheme.typography.bodySmall)
                Text(
                    stringResource(R.string.warning_screen_on_only),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (isMac) {
                Text(stringResource(R.string.form_mac_rotation_note), style = MaterialTheme.typography.bodySmall)
            } else if (!isRule) {
                Text(stringResource(R.string.form_name_exact_note), style = MaterialTheme.typography.bodySmall)
                CheckRow(
                    checked = form.nameContains,
                    text = stringResource(R.string.form_name_contains),
                    onChange = { c -> viewModel.update { it.copy(nameContains = c) } },
                )
                CheckRow(
                    checked = form.nameIgnoreCase,
                    text = stringResource(R.string.form_name_ignore_case),
                    onChange = { c -> viewModel.update { it.copy(nameIgnoreCase = c) } },
                )
                if (form.nameContains || form.nameIgnoreCase) {
                    Text(
                        stringResource(R.string.warning_screen_on_only),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            OutlinedTextField(
                value = form.cooldownText,
                onValueChange = { v -> viewModel.update { it.copy(cooldownText = v) } },
                label = { Text(stringResource(R.string.form_cooldown)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = ValidationError.COOLDOWN_INVALID in errors,
                supportingText = errorText(errors, ValidationError.COOLDOWN_INVALID to R.string.error_cooldown_invalid),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = form.minRssiText,
                onValueChange = { v -> viewModel.update { it.copy(minRssiText = v) } },
                label = { Text(stringResource(R.string.form_min_rssi)) },
                singleLine = true,
                isError = ValidationError.RSSI_INVALID in errors,
                supportingText = errorText(errors, ValidationError.RSSI_INVALID to R.string.error_rssi_invalid)
                    ?: { Text(stringResource(R.string.form_min_rssi_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )

            Text(stringResource(R.string.form_sound_title), style = MaterialTheme.typography.labelLarge)
            SoundChooser(uri = form.soundUri, onChange = { u -> viewModel.update { it.copy(soundUri = u) } })

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.toggleable(
                    value = form.enabled,
                    role = Role.Switch,
                    onValueChange = { c -> viewModel.update { it.copy(enabled = c) } },
                ),
            ) {
                Text(
                    stringResource(R.string.form_enabled),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Switch(checked = form.enabled, onCheckedChange = null)
            }

            if (viewModel.saveFailed) {
                Text(
                    stringResource(R.string.form_save_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Button(
                onClick = viewModel::save,
                enabled = !viewModel.saving && !viewModel.loading,
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
            ) { Text(stringResource(R.string.action_save)) }
        }
    }
}

@Composable
private fun CheckRow(checked: Boolean, text: String, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Returns a supporting-text lambda for the first matching error, or null when there is none. */
@Composable
private fun errorText(
    errors: Set<ValidationError>,
    vararg mapping: Pair<ValidationError, Int>,
): (@Composable () -> Unit)? {
    val match = mapping.firstOrNull { it.first in errors } ?: return null
    val message = stringResource(match.second)
    return { Text(message) }
}
