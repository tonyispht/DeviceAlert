package io.github.tonyispht.devicealert.ui.guard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.core.guard.GuardConfig
import io.github.tonyispht.devicealert.core.guard.GuardEngine
import io.github.tonyispht.devicealert.core.guard.GuardKind
import io.github.tonyispht.devicealert.core.guard.GuardPhase
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.theme.Neon
import java.text.DateFormat
import java.util.Date

/** Guard: learns what is normally around, then warns about newcomers, trackers and devices that follow you between places. */
@Composable
fun GuardScreen(onClose: () -> Unit) {
    val guard = (LocalContext.current.applicationContext as DeviceAlertApp).container.guardController
    val ui by guard.state.collectAsStateWithLifecycle()
    val cfg = ui.config
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onClose) { Text("BACK") }
            Text("GUARD", style = MaterialTheme.typography.titleMedium, color = Neon.Green, modifier = Modifier.weight(1f))
            Switch(checked = ui.enabled, onCheckedChange = { guard.setEnabled(it) })
        }
        NeonPanel(Modifier.fillMaxWidth(), accent = Neon.Cyan) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    when (ui.phase) {
                        GuardPhase.OFF -> "Off"
                        GuardPhase.LEARNING -> "Learning \"${ui.learningName}\" (${cfg.learnSeconds / 60} min). Stay put."
                        GuardPhase.GUARDING -> ui.here?.let { if (it.saved) "Guarding · at ${it.name}" else "Guarding · somewhere new" } ?: "Guarding · place unknown"
                    },
                    color = Neon.Cyan, style = MaterialTheme.typography.titleSmall,
                )
                Text("${ui.places.size} learned places · ${ui.tracked} devices being watched", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
                ui.note?.let { Text(it, color = Neon.Magenta, style = MaterialTheme.typography.bodySmall) }
                Text(
                    "Works while the app is open, and in the background while monitoring is running. With the screen off Android only lets it hear the big makers (Apple, Samsung, Microsoft, Google) and your watched devices. Newcomer warnings are only given at places you have taught it. Nothing leaves your phone.",
                    color = Neon.TextDim, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Text("PLACES", style = MaterialTheme.typography.labelMedium, color = Neon.Cyan)
        ui.places.forEach { place ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(place.name + if (ui.here?.id == place.id) "  (here)" else "", style = MaterialTheme.typography.bodyMedium)
                    Text("${place.usual.size} usual devices · ${place.wifi.size} Wi-Fi", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = { guard.learn(place.name) }, enabled = ui.enabled) { Text("RELEARN") }
                OutlinedButton(onClick = { guard.removePlace(place.id) }) { Text("X") }
            }
        }
        var newName by remember { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = newName, onValueChange = { newName = it.take(GuardEngine.MAX_NAME) },
                label = { Text("Name this place (Work, Truck…)") }, singleLine = true, modifier = Modifier.weight(1f),
            )
            OutlinedButton(onClick = { guard.learn(newName); newName = "" }, enabled = ui.enabled && newName.isNotBlank()) { Text("LEARN") }
        }
        Toggle("Alert on devices not seen while learning", cfg.baselineAlert) { guard.setConfig(cfg.copy(baselineAlert = it)) }
        Toggle("Alert on devices that follow me between places", cfg.follow) { guard.setConfig(cfg.copy(follow = it)) }
        Stepper("Places before 'following'", cfg.followPlaces, 2, 8) { guard.setConfig(cfg.copy(followPlaces = it)) }
        Stepper("Minutes before 'following'", cfg.followMinutes, 5, 120, step = 5) { guard.setConfig(cfg.copy(followMinutes = it)) }
        Stepper("Learning minutes", cfg.learnSeconds / 60, 1, 30) { guard.setConfig(cfg.copy(learnSeconds = it * 60)) }

        Text("ALERTS", style = MaterialTheme.typography.labelMedium, color = Neon.Cyan)
        if (ui.log.isEmpty()) Text("Nothing yet.", color = Neon.TextDim)
        val fmt = DateFormat.getTimeInstance(DateFormat.SHORT)
        ui.log.forEach { line ->
            val color = when (line.alert.kind) {
                GuardKind.TRACKER -> Neon.Red
                GuardKind.FOLLOWING -> Neon.Magenta
                GuardKind.NEWCOMER -> Neon.Cyan
                GuardKind.GROUP -> Neon.Red
            }
            Text("${fmt.format(Date(line.atMillis))} · ${line.alert.kind.name.lowercase()} · ${line.alert.label}", color = color, style = MaterialTheme.typography.labelMedium)
            Text(line.alert.detail, color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
private fun Stepper(label: String, value: Int, min: Int, max: Int, step: Int = 1, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = { onChange((value - step).coerceAtLeast(min)) }) { Text("-") }
        Text("$value", style = MaterialTheme.typography.titleSmall)
        OutlinedButton(onClick = { onChange((value + step).coerceAtMost(max)) }) { Text("+") }
    }
}
