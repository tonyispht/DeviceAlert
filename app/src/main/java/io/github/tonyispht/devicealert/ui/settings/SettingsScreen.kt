@file:OptIn(ExperimentalLayoutApi::class)

package io.github.tonyispht.devicealert.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import io.github.tonyispht.devicealert.ui.common.InfoTip
import io.github.tonyispht.devicealert.ui.common.NeonTopBar
import io.github.tonyispht.devicealert.ui.common.TitleWithTip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.alert.PlayResult
import io.github.tonyispht.devicealert.alert.SoundSupport
import io.github.tonyispht.devicealert.core.ScanModeSetting
import io.github.tonyispht.devicealert.ui.common.SoundChooser

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenUpdates: () -> Unit,
    databaseInfo: Map<String, String> = emptyMap(),
    /** The "Game" block (show or hide the game). Supplied by the caller so this screen knows nothing about the game. */
    gameSection: @Composable () -> Unit = {},
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumeTick++
        onPauseOrDispose { }
    }
    val volumeZero = remember(resumeTick) { SoundSupport.isAlarmVolumeZero(context) }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            NeonTopBar(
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
            OutlinedButton(onClick = onOpenUpdates) { Text(stringResource(R.string.settings_open_updates)) }
            AppLockSection()
            gameSection()
            TitleWithTip(stringResource(R.string.settings_categories_title), stringResource(R.string.settings_categories_note))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                io.github.tonyispht.devicealert.core.DeviceCategory.entries.forEach { c ->
                    val on = c.name in settings.watchedCategories
                    androidx.compose.material3.FilterChip(
                        selected = on,
                        onClick = { viewModel.setCategoryWatched(c.name, !on) },
                        label = { Text(c.label) },
                    )
                }
            }

            Text(stringResource(R.string.settings_scan_mode_title), style = MaterialTheme.typography.titleMedium)
            Column(Modifier.selectableGroup()) {
                ScanModeOption(ScanModeSetting.LOW_LATENCY, R.string.settings_scan_mode_low_latency, settings.scanMode, viewModel::setScanMode)
                ScanModeOption(ScanModeSetting.BALANCED, R.string.settings_scan_mode_balanced, settings.scanMode, viewModel::setScanMode)
                ScanModeOption(ScanModeSetting.LOW_POWER, R.string.settings_scan_mode_low_power, settings.scanMode, viewModel::setScanMode)
            }

            NumberSetting(
                title = R.string.settings_gone_title,
                help = R.string.settings_gone_text,
                error = R.string.settings_gone_error,
                current = settings.goneSeconds,
                field = viewModel.gone,
            )

            TitleWithTip(
                stringResource(R.string.settings_sound_title),
                stringResource(R.string.settings_sound_text) + "\n\n" + stringResource(R.string.settings_dnd_note) + "\n\n" + stringResource(R.string.settings_headphones_note),
            )
            SoundChooser(uri = settings.soundUri, onChange = viewModel::setSound)
            if (volumeZero) {
                Text(
                    stringResource(R.string.settings_volume_warning),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = viewModel::testSound) { Text(stringResource(R.string.settings_test_sound)) }
                OutlinedButton(onClick = viewModel::silenceTest) { Text(stringResource(R.string.alert_action_silence)) }
            }
            viewModel.testResult?.let {
                Text(
                    stringResource(
                        when (it) {
                            PlayResult.PLAYED -> R.string.settings_test_played
                            PlayResult.BLOCKED -> R.string.settings_test_blocked
                            PlayResult.FAILED -> R.string.settings_test_failed
                            PlayResult.NO_ROUTE -> R.string.settings_test_no_route
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            NumberSetting(
                title = R.string.settings_duration_title,
                help = null,
                error = R.string.settings_duration_error,
                current = settings.alertSeconds,
                field = viewModel.duration,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.toggleable(value = settings.soundEnabled, role = Role.Switch, onValueChange = viewModel::setSoundEnabled),
            ) {
                Text(stringResource(R.string.settings_sound_enabled), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = settings.soundEnabled, onCheckedChange = null)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).toggleable(value = settings.autoReadNames, role = Role.Switch, onValueChange = viewModel::setAutoReadNames),
                ) {
                    Text(stringResource(R.string.settings_auto_names), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = settings.autoReadNames, onCheckedChange = null)
                }
                InfoTip(stringResource(R.string.settings_auto_names_note), title = stringResource(R.string.settings_auto_names))
            }
            var confirmForget by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            OutlinedButton(onClick = { confirmForget = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_forget_names)) }
            if (confirmForget) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { confirmForget = false },
                    title = { Text(stringResource(R.string.settings_forget_names)) },
                    text = { Text(stringResource(R.string.settings_forget_names_text)) },
                    confirmButton = { TextButton(onClick = { confirmForget = false; viewModel.forgetReadNames() }) { Text(stringResource(R.string.settings_forget_confirm)) } },
                    dismissButton = { TextButton(onClick = { confirmForget = false }) { Text(stringResource(R.string.action_cancel)) } },
                )
            }
            // Device collection: how much is kept, and forgetting it.
            val collectionCount by viewModel.collectionCount.collectAsStateWithLifecycle()
            var confirmForgetCollection by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            Text(stringResource(R.string.settings_collection_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.settings_collection_text, collectionCount), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.settings_collection_cap), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                io.github.tonyispht.devicealert.core.CollectionRetention.CAPS.forEach { cap ->
                    androidx.compose.material3.FilterChip(
                        selected = settings.collectionCap == cap,
                        onClick = { viewModel.setCollectionCap(cap) },
                        label = { Text(java.text.NumberFormat.getIntegerInstance().format(cap)) },
                    )
                }
            }
            Text(stringResource(R.string.settings_collection_age), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                io.github.tonyispht.devicealert.core.CollectionRetention.AGE_DAYS.forEach { days ->
                    androidx.compose.material3.FilterChip(
                        selected = settings.collectionMaxAgeDays == days,
                        onClick = { viewModel.setCollectionMaxAgeDays(days) },
                        label = {
                            Text(
                                when (days) {
                                    0 -> stringResource(R.string.settings_collection_age_forever)
                                    365 -> stringResource(R.string.settings_collection_age_year)
                                    180 -> stringResource(R.string.settings_collection_age_6_months)
                                    else -> stringResource(R.string.settings_collection_age_3_months)
                                },
                            )
                        },
                    )
                }
            }
            Text(stringResource(R.string.settings_collection_favorites_note), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { confirmForgetCollection = true }, enabled = collectionCount > 0, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.settings_forget_collection))
            }
            if (confirmForgetCollection) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { confirmForgetCollection = false },
                    title = { Text(stringResource(R.string.settings_forget_collection)) },
                    text = { Text(stringResource(R.string.settings_forget_collection_text, collectionCount)) },
                    confirmButton = {
                        TextButton(onClick = { confirmForgetCollection = false; viewModel.forgetCollection() }) {
                            Text(stringResource(R.string.settings_forget_collection_confirm))
                        }
                    },
                    dismissButton = { TextButton(onClick = { confirmForgetCollection = false }) { Text(stringResource(R.string.action_cancel)) } },
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.toggleable(value = settings.newDeviceSound, role = Role.Switch, onValueChange = viewModel::setNewDeviceSound),
            ) {
                Text(stringResource(R.string.settings_new_device_sound), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = settings.newDeviceSound, onCheckedChange = null)
            }
            if (settings.newDeviceSound) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    io.github.tonyispht.devicealert.core.NewDeviceSoundKind.entries.forEach { k ->
                        androidx.compose.material3.FilterChip(
                            selected = settings.newDeviceSoundKind == k.name,
                            onClick = {
                                viewModel.setNewDeviceSoundKind(k.name)
                                io.github.tonyispht.devicealert.alert.NewDeviceSound.get(context).play(k)
                            },
                            label = { Text(k.label) },
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.toggleable(value = settings.vibrate, role = Role.Switch, onValueChange = viewModel::setVibrate),
            ) {
                Text(stringResource(R.string.settings_vibrate), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = settings.vibrate, onCheckedChange = null)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.toggleable(value = settings.trackerAlerts, role = Role.Switch, onValueChange = viewModel::setTrackerAlerts),
            ) {
                Text(stringResource(R.string.settings_tracker_switch), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                InfoTip(stringResource(R.string.settings_tracker_text), title = stringResource(R.string.settings_tracker_switch))
                Switch(checked = settings.trackerAlerts, onCheckedChange = null)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.toggleable(
                    value = settings.trackerScreenOff, enabled = settings.trackerAlerts, role = Role.Switch,
                    onValueChange = viewModel::setTrackerScreenOff,
                ),
            ) {
                Text(stringResource(R.string.settings_tracker_off_switch), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                InfoTip(stringResource(R.string.settings_tracker_off_text), title = stringResource(R.string.settings_tracker_off_switch))
                Switch(checked = settings.trackerScreenOff, onCheckedChange = null, enabled = settings.trackerAlerts)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.toggleable(value = settings.keepScreenOn, role = Role.Switch, onValueChange = viewModel::setKeepScreenOn),
            ) {
                Text(stringResource(R.string.settings_keep_screen_on), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                InfoTip(stringResource(R.string.settings_keep_screen_on_text), title = stringResource(R.string.settings_keep_screen_on))
                Switch(checked = settings.keepScreenOn, onCheckedChange = null)
            }
            val hiddenDevices by viewModel.hidden.collectAsStateWithLifecycle()
            if (hiddenDevices.entries.isNotEmpty()) {
                TitleWithTip(stringResource(R.string.settings_hidden_title, hiddenDevices.entries.size), stringResource(R.string.settings_hidden_text))
                hiddenDevices.entries.forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            listOf(d.label, d.address).filter { it.isNotEmpty() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                        )
                        TextButton(onClick = { viewModel.unhide(d.address) }) { Text(stringResource(R.string.settings_hidden_show)) }
                    }
                }
            }
            val hideRules by viewModel.hideRules.collectAsStateWithLifecycle()
            TitleWithTip(stringResource(R.string.settings_hide_rules_title, hideRules.rules.size), stringResource(R.string.settings_hide_rules_text))
            HideRuleForm(onAdd = viewModel::addHideRule)
            if (!hideRules.isEmpty()) {
                hideRules.rules.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            r.describe(),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                        )
                        TextButton(onClick = { viewModel.removeHideRule(r) }) { Text(stringResource(R.string.settings_hidden_show)) }
                    }
                }
            }
            val ignored by viewModel.ignored.collectAsStateWithLifecycle()
            if (ignored.entries.isNotEmpty()) {
                TitleWithTip(stringResource(R.string.settings_ignored_title, ignored.entries.size), stringResource(R.string.settings_ignored_text))
                ignored.entries.forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            listOf(d.label, d.address).filter { it.isNotEmpty() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                        )
                        TextButton(onClick = { viewModel.unignore(d.address) }) { Text(stringResource(R.string.settings_ignored_remove)) }
                    }
                }
            }
            val flashContext = androidx.compose.ui.platform.LocalContext.current
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.toggleable(value = settings.screenFlash, role = Role.Switch, onValueChange = viewModel::setScreenFlash),
            ) {
                Text(stringResource(R.string.settings_flash_switch), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                InfoTip(stringResource(R.string.settings_flash_text), title = stringResource(R.string.settings_flash_switch))
                Switch(checked = settings.screenFlash, onCheckedChange = null)
            }
            val fullScreenOk = io.github.tonyispht.devicealert.flash.FlashLauncher.fullScreenAllowed(flashContext)
            val overlayOk = io.github.tonyispht.devicealert.flash.FlashLauncher.overlayAllowed(flashContext)
            OutlinedButton(onClick = { flashContext.startActivity(io.github.tonyispht.devicealert.flash.FlashLauncher.fullScreenSettingsIntent(flashContext)) }) {
                Text(stringResource(if (fullScreenOk) R.string.settings_flash_fullscreen_ok else R.string.settings_flash_fullscreen))
            }
            OutlinedButton(onClick = { flashContext.startActivity(io.github.tonyispht.devicealert.flash.FlashLauncher.overlaySettingsIntent(flashContext)) }) {
                Text(stringResource(if (overlayOk) R.string.settings_flash_overlay_ok else R.string.settings_flash_overlay))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.toggleable(value = settings.singleLineList, role = Role.Switch, onValueChange = viewModel::setSingleLineList),
            ) {
                Text(stringResource(R.string.settings_single_line), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                InfoTip(stringResource(R.string.settings_single_line_text), title = stringResource(R.string.settings_single_line))
                Switch(checked = settings.singleLineList, onCheckedChange = null)
            }
            TitleWithTip(stringResource(R.string.settings_vehicle_title), stringResource(R.string.settings_vehicle_text))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.toggleable(value = settings.vehicleWifi, role = Role.Switch, onValueChange = viewModel::setVehicleWifi),
            ) {
                Text(stringResource(R.string.settings_vehicle_switch), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = settings.vehicleWifi, onCheckedChange = null)
            }
            TitleWithTip(stringResource(R.string.settings_classic_title), stringResource(R.string.settings_classic_text))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.toggleable(value = settings.classicDiscovery, role = Role.Switch, onValueChange = viewModel::setClassicDiscovery),
            ) {
                Text(stringResource(R.string.settings_classic_switch), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = settings.classicDiscovery, onCheckedChange = null)
            }
            ExternalAdapterSection()
            NumberSetting(
                title = R.string.settings_snooze_title,
                help = null,
                error = R.string.settings_snooze_error,
                current = settings.snoozeMinutes,
                field = viewModel.snooze,
            )

            OutlinedButton(onClick = onOpenDiagnostics) { Text(stringResource(R.string.settings_open_diagnostics)) }
            var showCredits by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            OutlinedButton(onClick = { showCredits = true }) { Text(stringResource(R.string.settings_credits)) }
            if (showCredits) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { showCredits = false },
                    title = { Text(stringResource(R.string.settings_credits)) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.credits_intro_sound))
                            TextButton(onClick = { openUrl(context, "https://pixabay.com/users/dragon-studio-38165424/?utm_source=link-attribution&utm_medium=referral&utm_campaign=music&utm_content=478365") }) { Text("DRAGON-STUDIO") }
                            TextButton(onClick = { openUrl(context, "https://pixabay.com//?utm_source=link-attribution&utm_medium=referral&utm_campaign=music&utm_content=478365") }) { Text("Pixabay") }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showCredits = false }) { Text(stringResource(R.string.action_ok)) } },
                )
            }

            TitleWithTip(stringResource(R.string.settings_limits_title), stringResource(R.string.settings_limits_text))
            if (databaseInfo.isNotEmpty()) {
                val vendors = listOf("oui_ma_l", "oui_ma_m", "oui_ma_s").sumOf { databaseInfo[it]?.toIntOrNull() ?: 0 }
                Text(stringResource(R.string.settings_database_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.settings_database_text, "%,d".format(vendors), databaseInfo["companies"] ?: "?", databaseInfo["built"] ?: "?"),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            OutlinedButton(onClick = viewModel::updateRules, enabled = !viewModel.rulesBusy, modifier = Modifier.fillMaxWidth()) { Text("Update device rules") }
            Text(
                viewModel.rulesStatus ?: "Downloads a newer device rule list from the project's GitHub page when you tap. Nothing is downloaded otherwise.",
                style = MaterialTheme.typography.bodySmall,
            )
            val taught by viewModel.taught.collectAsStateWithLifecycle()
            if (taught.isNotEmpty()) {
                Text("Rules you taught the app (${taught.size})", style = MaterialTheme.typography.titleMedium)
                taught.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            r.type + (if (r.model.isNotBlank()) " · " + r.model else "") + "  (" + r.kind.replace('_', ' ') + " " + r.pattern + ")",
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 2,
                        )
                        TextButton(onClick = { viewModel.removeTaught(r) }) { Text(stringResource(R.string.settings_ignored_remove)) }
                    }
                }
            }
            TextButton(onClick = {
                runCatching {
                    flashContext.startActivity(
                        Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://dontkillmyapp.com")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }) { Text(stringResource(R.string.home_battery_help)) }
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

@Composable
private fun NumberSetting(title: Int, help: Int?, error: Int, current: Int, field: NumberField) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TitleWithTip(stringResource(title), help?.let { stringResource(it) })
        OutlinedTextField(
            value = field.input ?: current.toString(),
            onValueChange = field::edit,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = field.error,
            supportingText = if (field.error) {
                { Text(stringResource(error)) }
            } else null,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(onClick = field::apply, enabled = field.input != null) {
            Text(stringResource(R.string.settings_apply))
        }
    }
}

private fun openUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Pick how to match (name is / starts with / contains / type / category), type the text or pick a category, and add. */
@Composable
private fun HideRuleForm(onAdd: (io.github.tonyispht.devicealert.core.HideRule) -> Unit) {
    var kind by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(io.github.tonyispht.devicealert.core.HideKind.NAME_CONTAINS) }
    var text by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.settings_hide_add), style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            io.github.tonyispht.devicealert.core.HideKind.entries.forEach { k ->
                androidx.compose.material3.FilterChip(selected = kind == k, onClick = { kind = k; text = "" }, label = { Text(k.label) })
            }
        }
        if (kind == io.github.tonyispht.devicealert.core.HideKind.CATEGORY) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                io.github.tonyispht.devicealert.core.DeviceCategory.entries.filter { it != io.github.tonyispht.devicealert.core.DeviceCategory.OTHER }.forEach { c ->
                    androidx.compose.material3.FilterChip(
                        selected = false,
                        onClick = { onAdd(io.github.tonyispht.devicealert.core.HideRule(kind, c.name)) },
                        label = { Text(c.label) },
                    )
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(80) },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.settings_hide_add_hint)) },
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = { onAdd(io.github.tonyispht.devicealert.core.HideRule(kind, text)); text = "" }, enabled = text.isNotBlank()) {
                    Text(stringResource(R.string.settings_hide_add_button))
                }
            }
        }
    }
}
