package io.github.tonyispht.devicealert.ui.cluster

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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.core.cluster.ClusterCatalog
import io.github.tonyispht.devicealert.core.cluster.ClusterController
import io.github.tonyispht.devicealert.core.cluster.ClusterGroup
import io.github.tonyispht.devicealert.core.cluster.ClusterHit
import io.github.tonyispht.devicealert.core.cluster.Radio
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.theme.Neon
import java.text.DateFormat
import java.util.Date

fun clusterColor(group: ClusterGroup): Color = when (group) {
    ClusterGroup.SAFETY -> Neon.Red
    ClusterGroup.PLACES -> Neon.Cyan
    ClusterGroup.OUTINGS -> Neon.Green
}

/** Clusters: what the mix of devices around you suggests, with the evidence, and which kinds make a sound. */
@Composable
fun ClustersScreen(onClose: () -> Unit) {
    val controller = (LocalContext.current.applicationContext as DeviceAlertApp).container.clusterController
    val ui by controller.state.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onClose) { Text("BACK") }
            Text("CLUSTERS", style = MaterialTheme.typography.titleMedium, color = Neon.Green, modifier = Modifier.weight(1f))
            Switch(checked = ui.enabled, onCheckedChange = { controller.setEnabled(it) })
        }
        Text(
            "Groups of devices heard close together. These are guesses from names and maker codes, never proof. Nothing leaves your phone.",
            color = Neon.TextDim, style = MaterialTheme.typography.bodySmall,
        )
        ui.note?.let { Text(it, color = Neon.Magenta, style = MaterialTheme.typography.bodySmall) }

        Text("AROUND YOU NOW", style = MaterialTheme.typography.labelMedium, color = Neon.Cyan)
        if (ui.hits.isEmpty()) Text("Nothing recognised.", color = Neon.TextDim)
        ui.hits.forEach { HitPanel(it, controller) }
        if (ui.ignoredCount > 0) {
            TextButton(onClick = { controller.clearIgnored() }) { Text("COUNT ALL DEVICES AGAIN (${ui.ignoredCount} ignored)") }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Classic Bluetooth check (for skimmer modules; uses more battery)", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = ui.classic, onCheckedChange = { controller.setClassic(it) })
        }

        Text("WHAT IT LOOKS FOR · switch on = notification and sound", style = MaterialTheme.typography.labelMedium, color = Neon.Cyan)
        ClusterGroup.entries.forEach { group ->
            Text(group.label.uppercase(), style = MaterialTheme.typography.labelMedium, color = clusterColor(group))
            ClusterCatalog.all.filter { it.group == group }.forEach { def ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(def.title, style = MaterialTheme.typography.bodyMedium)
                        Text(def.looksFor, color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = def.id in ui.alerting, onCheckedChange = { controller.setAlerting(def.id, it) })
                }
            }
        }
        Text("Devices following you as a group are handled by Guard.", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)

        Text("EARLIER", style = MaterialTheme.typography.labelMedium, color = Neon.Cyan)
        if (ui.log.isEmpty()) Text("Nothing yet.", color = Neon.TextDim)
        val fmt = DateFormat.getTimeInstance(DateFormat.SHORT)
        ui.log.forEach {
            Text("${fmt.format(Date(it.atMillis))} · ${it.title}", style = MaterialTheme.typography.labelMedium)
            Text(it.detail, color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun HitPanel(hit: ClusterHit, controller: ClusterController) {
    val color = clusterColor(hit.def.group)
    NeonPanel(Modifier.fillMaxWidth(), accent = color) {
        Column(Modifier.padding(10.dp)) {
            Text("${hit.confidence.label}: ${hit.def.title}", color = color, style = MaterialTheme.typography.titleSmall)
            hit.evidence.forEach { e ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.clue + if (e.count > 1) " ×${e.count}" else "", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${e.device} · ${if (e.radio == Radio.WIFI) "Wi-Fi" else "Bluetooth"} · ${e.rssi} dBm",
                            color = Neon.TextDim, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(onClick = { controller.ignore(e.keys) }) { Text("NOT THIS") }
                }
            }
        }
    }
}
