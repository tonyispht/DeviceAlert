package io.github.tonyispht.devicealert.ui.nearby

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.scan.GattLive
import io.github.tonyispht.devicealert.scan.GattNotifier
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.theme.Neon

/** Connects on request and shows every value the device pushes. Stops (and disconnects) when closed or when the sheet goes away. */
@Composable
fun LiveDataPanel(address: String) {
    val context = LocalContext.current
    var on by rememberSaveable(address) { mutableStateOf(false) }
    var status by remember(address) { mutableStateOf<String?>(null) }
    val values = remember(address) { mutableStateMapOf<String, String>() }
    OutlinedButton(onClick = { on = !on }, modifier = Modifier.fillMaxWidth()) {
        Text(if (on) "STOP LIVE DATA" else "LIVE DATA (CONNECT AND LISTEN)")
    }
    if (on) {
        LaunchedEffect(address) {
            status = "Connecting..."
            GattNotifier(context).listen(address).collect { e ->
                when (e) {
                    GattLive.Connecting -> status = "Connecting..."
                    is GattLive.Subscribed -> { (context.applicationContext as DeviceAlertApp).container.gameRepository.record(io.github.tonyispht.devicealert.core.GameEvent.Action(io.github.tonyispht.devicealert.core.GameAction.CONNECT)); status = "Listening to ${e.count} live value(s). Waiting for updates." }
                    is GattLive.Value -> {
                        status = "Live"
                        values[(e.label ?: e.characteristic)] = e.text
                    }
                    is GattLive.Failed -> { status = e.reason; on = false }
                }
            }
        }
        NeonPanel(Modifier.fillMaxWidth(), accent = Neon.Green) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Neon.TextDim) }
                values.entries.sortedBy { it.key }.forEach { (k, v) -> Text("$k: $v", style = MaterialTheme.typography.bodyMedium, color = Neon.Green) }
            }
        }
    }
}
