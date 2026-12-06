package io.github.tonyispht.devicealert.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.core.AppSettings
import io.github.tonyispht.devicealert.scan.ExternalAdapter
import io.github.tonyispht.devicealert.scan.ExternalAdapterStatus
import io.github.tonyispht.devicealert.ui.common.TitleWithTip
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
/** Settings block for scanning through a USB Bluetooth adapter. Self-contained: it reads the app container itself. */
@Composable
fun ExternalAdapterSection() {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as DeviceAlertApp).container }
    val adapter = container.externalAdapter
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val state by adapter.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    // While Settings is open the adapter is kept running so the status below is live.
    DisposableEffect(Unit) {
        adapter.acquire(ExternalAdapter.OWNER_SETTINGS)
        onDispose { adapter.release(ExternalAdapter.OWNER_SETTINGS) }
    }

    TitleWithTip(
        "External Bluetooth adapter (USB)",
        "Scan through a USB Bluetooth adapter plugged into the phone's USB port. It hears every advertisement, so name, " +
            "address-prefix and device-rule watches also work with the screen off. Adapters that need a firmware upload " +
            "cannot be used. The adapter is for scanning only, not for headphones.",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.toggleable(
            value = settings.externalAdapter,
            role = Role.Switch,
            onValueChange = { on ->
                scope.launch { container.settingsRepository.setExternalAdapter(on) }
                if (on) adapter.requestPermission()
            },
        ),
    ) {
        Text("Use an external USB adapter", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = settings.externalAdapter, onCheckedChange = null)
    }
    if (settings.externalAdapter) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                when (state.status) {
                    ExternalAdapterStatus.OFF -> "Starting…"
                    ExternalAdapterStatus.NO_ADAPTER -> "No adapter found. Plug it in."
                    ExternalAdapterStatus.NEEDS_PERMISSION -> "Waiting for permission to use the adapter."
                    ExternalAdapterStatus.STARTING -> "Starting the adapter…"
                    ExternalAdapterStatus.SCANNING -> "Scanning (${state.mode ?: "?"}), ${state.packets} packets"
                    ExternalAdapterStatus.ERROR -> "Problem with the adapter."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            state.deviceLabel?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            state.controller?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            state.technical?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (state.status == ExternalAdapterStatus.SCANNING) {
                Text("Adapter events ${state.events}, advertising reports ${state.reports}", style = MaterialTheme.typography.bodySmall)
            }
            state.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = adapter::requestPermission) { Text("Allow USB access") }
            OutlinedButton(onClick = adapter::refresh) { Text("Check again") }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.toggleable(
                value = settings.externalAdapterWakeLock,
                role = Role.Switch,
                onValueChange = { scope.launch { container.settingsRepository.setExternalAdapterWakeLock(it) } },
            ),
        ) {
            Text(
                "Keep the phone awake while monitoring with the adapter",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
            )
            Switch(checked = settings.externalAdapterWakeLock, onCheckedChange = null)
        }
        Text(
            "Needed for scanning with the screen off. Uses more battery.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
