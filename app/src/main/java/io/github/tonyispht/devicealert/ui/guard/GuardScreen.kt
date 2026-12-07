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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.core.guard.GuardConfig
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
                        GuardPhase.LEARNING -> "Learning what is normally around you (${cfg.learnSeconds / 60} min). Stay put."
                        GuardPhase.GUARDING -> "Guarding"
                    },
                    color = Neon.Cyan, style = MaterialTheme.typography.titleSmall,
                )
                Text("${ui.baselineSize} usual devices · ${ui.places} places · ${ui.tracked} being watched", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
                ui.note?.let { Text(it, color = Neon.Magenta, style = MaterialTheme.typography.bodySmall) }
                Text(
                    "The guard works while the app is open on the home screen and scanning. Wi-Fi networks nearby tell it which place you are in. Nothing leaves your phone.",
                    color = Neon.TextDim, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Toggle("Alert on devices not seen while learning", cfg.baselineAlert) { guard.setConfig(cfg.copy(baselineAlert = it)) }
        Toggle("Alert on devices that follow me between places", cfg.follow) { guard.setConfig(cfg.copy(follow = it)) }
        Stepper("Places before 'following'", cfg.followPlaces, 2, 8) { guard.setConfig(cfg.copy(followPlaces = it)) }
        Stepper("Minutes before 'following'", cfg.followMinutes, 5, 120, step = 5) { guard.setConfig(cfg.copy(followMinutes = it)) }
        Stepper("Learning minutes", cfg.learnSeconds / 60, 1, 30) { guard.setConfig(cfg.copy(learnSeconds = it * 60)) }
        OutlinedButton(onClick = { guard.relearn() }, modifier = Modifier.fillMaxWidth()) { Text("LEARN THIS PLACE AGAIN") }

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
