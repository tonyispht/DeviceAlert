package io.github.tonyispht.devicealert.ui.update

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import io.github.tonyispht.devicealert.ui.common.NeonTopBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.update.UpdateInstaller
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateScreen(viewModel: UpdateViewModel, message: StateFlow<String?>, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val installerMessage by message.collectAsStateWithLifecycle()
    val ui = viewModel.ui

    // Returning from the "allow installs" system screen: go back to the offer so the user can press Install again.
    LifecycleResumeEffect(Unit) {
        if (ui is UpdateUi.NeedsInstallPermission && UpdateInstaller.canInstall(context)) viewModel.check()
        onPauseOrDispose { }
    }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            NeonTopBar(
                title = { Text(stringResource(R.string.update_title)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.update_installed, viewModel.installedVersion), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.update_privacy), style = MaterialTheme.typography.bodySmall)

            when (ui) {
                UpdateUi.Idle -> OutlinedButton(onClick = viewModel::check) { Text(stringResource(R.string.update_check)) }
                UpdateUi.Checking -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(R.string.update_checking))
                }
                UpdateUi.UpToDate -> {
                    Text(stringResource(R.string.update_up_to_date))
                    OutlinedButton(onClick = viewModel::check) { Text(stringResource(R.string.update_check)) }
                }
                is UpdateUi.Available -> {
                    val i = ui.info
                    Text(stringResource(R.string.update_available, i.versionName), style = MaterialTheme.typography.titleMedium)
                    if (i.prerelease) Text(stringResource(R.string.update_is_prerelease), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.update_size, i.sizeBytes / 1_000_000.0), style = MaterialTheme.typography.bodySmall)
                    if (i.sha256 == null) Text(stringResource(R.string.update_no_checksum), style = MaterialTheme.typography.bodySmall)
                    if (i.notes.isNotEmpty()) Text(i.notes, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { viewModel.downloadAndInstall(i) }) { Text(stringResource(R.string.update_download_install)) }
                }
                is UpdateUi.Downloading -> {
                    val fraction = if (ui.total > 0) (ui.done.toFloat() / ui.total).coerceIn(0f, 1f) else 0f
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                    Text(stringResource(R.string.update_downloading, ui.done / 1_000_000.0, ui.total / 1_000_000.0))
                    OutlinedButton(onClick = viewModel::cancel) { Text(stringResource(R.string.action_cancel)) }
                }
                is UpdateUi.Handoff -> Text(stringResource(R.string.update_handoff))
                is UpdateUi.Error -> {
                    Text(stringResource(R.string.update_error, ui.message), color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = viewModel::check) { Text(stringResource(R.string.update_check)) }
                }
                UpdateUi.NeedsInstallPermission -> {
                    Text(stringResource(R.string.update_needs_permission))
                    OutlinedButton(onClick = { context.startActivity(UpdateInstaller.allowInstallsIntent(context)) }) {
                        Text(stringResource(R.string.update_allow_installs))
                    }
                }
            }

            installerMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.toggleable(value = settings.autoUpdateCheck, role = Role.Switch, onValueChange = viewModel::setAuto),
            ) {
                Text(stringResource(R.string.update_auto), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = settings.autoUpdateCheck, onCheckedChange = null)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.toggleable(value = settings.updatePrereleases, role = Role.Switch, onValueChange = viewModel::setPrereleases),
            ) {
                Text(stringResource(R.string.update_prereleases), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = settings.updatePrereleases, onCheckedChange = null)
            }
        }
    }
}
