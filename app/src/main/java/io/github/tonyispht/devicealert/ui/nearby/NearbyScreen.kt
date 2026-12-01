package io.github.tonyispht.devicealert.ui.nearby

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import io.github.tonyispht.devicealert.ui.common.SignalBars
import io.github.tonyispht.devicealert.ui.theme.Neon
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.MatchType
import io.github.tonyispht.devicealert.scan.NearbyDevice
import io.github.tonyispht.devicealert.scan.NearbyStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NearbyScreen(
    viewModel: NearbyViewModel,
    onBack: () -> Unit,
    onPick: (MatchType, String, String) -> Unit,
) {
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    var picked by remember { mutableStateOf<NearbyDevice?>(null) }

    // Scan only while this screen is visible.
    LifecycleResumeEffect(Unit) {
        viewModel.start()
        onPauseOrDispose { viewModel.stop() }
    }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            NeonTopBar(
                title = { Text(stringResource(R.string.nearby_title)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.nearby_intro), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(statusText(status)), style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = viewModel::rescan) { Text(stringResource(R.string.nearby_rescan)) }
                }
            }
            if (devices.isEmpty()) {
                item { Text(stringResource(R.string.nearby_empty), style = MaterialTheme.typography.bodyMedium) }
            }
            items(devices, key = { it.address }) { device ->
                NeonPanel(modifier = Modifier.fillMaxWidth().clickable { picked = device }, accent = Neon.Cyan) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SignalBars(device.rssi)
                        Column(Modifier.weight(1f)) {
                            Text(
                                device.name ?: stringResource(R.string.nearby_device_unnamed),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                stringResource(R.string.nearby_device_detail, device.address, device.rssi),
                                style = MaterialTheme.typography.bodySmall,
                                color = Neon.TextDim,
                            )
                        }
                    }
                }
            }
        }
    }

    picked?.let { device ->
        AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text(stringResource(R.string.nearby_pick_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.nearby_pick_address_warning), style = MaterialTheme.typography.bodySmall)
                    if (device.name != null) {
                        Text(stringResource(R.string.nearby_pick_name_warning), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Column {
                    TextButton(onClick = {
                        picked = null
                        onPick(MatchType.MAC, device.address, device.name ?: "")
                    }) { Text(stringResource(R.string.nearby_pick_by_address)) }
                    if (device.name != null) {
                        TextButton(onClick = {
                            picked = null
                            onPick(MatchType.NAME, device.name, device.name)
                        }) { Text(stringResource(R.string.nearby_pick_by_name)) }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { picked = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

private fun statusText(status: NearbyStatus): Int = when (status) {
    NearbyStatus.IDLE -> R.string.nearby_status_idle
    NearbyStatus.SCANNING -> R.string.nearby_status_scanning
    NearbyStatus.PERMISSION_MISSING -> R.string.nearby_status_permission
    NearbyStatus.BLUETOOTH_OFF -> R.string.nearby_status_bluetooth
    NearbyStatus.LOCATION_OFF -> R.string.nearby_status_location
    NearbyStatus.RATE_LIMITED -> R.string.nearby_status_rate
    NearbyStatus.FAILED -> R.string.nearby_status_failed
}
