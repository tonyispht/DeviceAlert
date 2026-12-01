package io.github.tonyispht.devicealert.ui.sensors

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.core.SensorHistory
import io.github.tonyispht.devicealert.core.SensorKind
import io.github.tonyispht.devicealert.core.SensorOp
import io.github.tonyispht.devicealert.core.SensorRule
import io.github.tonyispht.devicealert.core.SensorRules
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.common.NeonTopBar
import io.github.tonyispht.devicealert.ui.common.SectionLabel
import io.github.tonyispht.devicealert.ui.theme.Neon

private val RANGES = listOf("1 h" to 3_600_000L, "6 h" to 21_600_000L, "24 h" to 86_400_000L, "7 d" to 604_800_000L)

private fun valueText(kind: SensorKind, v: Double): String = when (kind) {
    SensorKind.TEMP -> "%.1f °C (%.1f °F)".format(v, SensorHistory.celsiusToFahrenheit(v))
    SensorKind.PRESSURE -> "%.1f hPa".format(v)
    else -> "%.0f %%".format(v)
}

private fun ago(millis: Long): String {
    val m = (System.currentTimeMillis() - millis) / 60_000
    return if (m < 1) "just now" else if (m < 60) "$m min ago" else "${m / 60} h ago"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SensorsScreen(viewModel: SensorsViewModel, onBack: () -> Unit) {
    val latest by viewModel.latest.collectAsStateWithLifecycle()
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val byDevice = latest.groupBy { it.address }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            NeonTopBar(
                title = { Text("SENSORS") },
                navigationIcon = { TextButton(onClick = { if (selected != null) selected = null else onBack() }) { Text("Back") } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val address = selected
            if (address == null) {
                item {
                    Text(
                        "Weather sensors and other devices that broadcast temperature, humidity, pressure or battery are recorded here for a week while the app is scanning (one value a minute). Open Home and keep the scan running.",
                        style = MaterialTheme.typography.bodySmall, color = Neon.TextDim,
                    )
                }
                if (byDevice.isEmpty()) item { Text("No sensor readings yet.", color = Neon.TextDim) }
                items(byDevice.keys.toList(), key = { it }) { addr ->
                    val samples = byDevice.getValue(addr)
                    NeonPanel(Modifier.fillMaxWidth().clickable { selected = addr }) {
                        Text(viewModel.nameOf(addr), style = MaterialTheme.typography.titleSmall, color = Neon.Green)
                        samples.sortedBy { it.kind.ordinal }.forEach { s ->
                            Text(s.kind.label + ": " + valueText(s.kind, s.value) + " · " + ago(s.timeMillis), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                val orphan = rules.filter { it.address !in byDevice.keys }
                if (orphan.isNotEmpty()) {
                    item { SectionLabel("Alert rules on devices not heard yet") }
                    items(orphan, key = { it.id }) { RuleRow(it, null, viewModel) }
                }
            } else {
                item { DeviceDetail(address, viewModel, byDevice[address].orEmpty().map { it.kind }, rules.filter { it.address == address }) }
            }
        }
    }
}

@Composable
private fun RuleRow(rule: SensorRule, latest: Double?, vm: SensorsViewModel) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(rule.deviceLabel, style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
            Text("Alert when " + SensorRules.describe(rule, null), style = MaterialTheme.typography.bodyMedium)
        }
        Switch(checked = rule.enabled, onCheckedChange = { vm.setRuleEnabled(rule.id, it) })
        TextButton(onClick = { vm.deleteRule(rule.id) }) { Text("Delete") }
    }
}

@Composable
private fun DeviceDetail(address: String, vm: SensorsViewModel, kinds: List<SensorKind>, rules: List<SensorRule>) {
    val available = kinds.distinct().sortedBy { it.ordinal }
    var kind by rememberSaveable { mutableStateOf(available.firstOrNull()?.name ?: SensorKind.TEMP.name) }
    var rangeIndex by rememberSaveable { mutableStateOf(1) }
    val current = SensorKind.parse(kind) ?: SensorKind.TEMP
    var points by remember { mutableStateOf<List<Pair<Long, Double>>>(emptyList()) }
    LaunchedEffect(address, kind, rangeIndex) {
        while (true) {
            points = vm.series(address, current, System.currentTimeMillis() - RANGES[rangeIndex].second)
            kotlinx.coroutines.delay(15_000)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(vm.nameOf(address), style = MaterialTheme.typography.titleMedium, color = Neon.Green)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            available.forEach { k -> FilterChip(selected = kind == k.name, onClick = { kind = k.name }, label = { Text(k.label) }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RANGES.forEachIndexed { i, r -> FilterChip(selected = rangeIndex == i, onClick = { rangeIndex = i }, label = { Text(r.first) }) }
        }
        NeonPanel(Modifier.fillMaxWidth()) {
            if (points.size < 2) {
                Text("Not enough readings in this range yet. A value is stored once a minute.", style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
            } else {
                val lo = points.minOf { it.second }
                val hi = points.maxOf { it.second }
                Text("min " + valueText(current, lo) + "  ·  max " + valueText(current, hi), style = MaterialTheme.typography.bodySmall)
                Text("now " + valueText(current, points.last().second) + " · ${points.size} readings", style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
                LineGraph(points)
            }
        }
        SectionLabel("Alerts for this device")
        rules.forEach { RuleRow(it, null, vm) }
        AddRule(address, vm, available.ifEmpty { SensorKind.entries })
        Text(
            "Sensor alerts are checked while the app is open and scanning. They are not checked when the screen is off or the app is closed.",
            style = MaterialTheme.typography.bodySmall, color = Neon.TextDim,
        )
    }
}

@Composable
private fun LineGraph(points: List<Pair<Long, Double>>) {
    val shown = SensorHistory.thin(points, 240)
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val t0 = shown.first().first.toDouble()
        val t1 = shown.last().first.toDouble().coerceAtLeast(t0 + 1)
        val lo = shown.minOf { it.second }
        val hi = shown.maxOf { it.second }
        val span = (hi - lo).coerceAtLeast(0.5)
        val pad = span * 0.1
        fun x(t: Long) = ((t - t0) / (t1 - t0) * size.width).toFloat()
        fun y(v: Double) = (size.height - ((v - (lo - pad)) / (span + 2 * pad) * size.height)).toFloat()
        for (i in 0..3) drawLine(Neon.Line.copy(alpha = 0.35f), Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1f)
        val path = Path()
        shown.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.first), y(p.second)) else path.lineTo(x(p.first), y(p.second)) }
        drawPath(path, Neon.Cyan, style = Stroke(width = 3f))
    }
}

@Composable
private fun AddRule(address: String, vm: SensorsViewModel, kinds: List<SensorKind>) {
    var op by rememberSaveable { mutableStateOf(SensorOp.ABOVE.name) }
    var kind by rememberSaveable { mutableStateOf(kinds.first().name) }
    var text by rememberSaveable { mutableStateOf("") }
    val sensorOp = SensorOp.valueOf(op)
    val sensorKind = SensorKind.parse(kind) ?: kinds.first()
    NeonPanel(Modifier.fillMaxWidth()) {
        Text("New alert", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SensorOp.entries.forEach { o -> FilterChip(selected = op == o.name, onClick = { op = o.name }, label = { Text(o.label) }) }
        }
        if (sensorOp != SensorOp.STALE) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                kinds.forEach { k -> FilterChip(selected = kind == k.name, onClick = { kind = k.name }, label = { Text(k.label) }) }
            }
        }
        OutlinedTextField(
            value = text, onValueChange = { text = it },
            label = { Text(if (sensorOp == SensorOp.STALE) "Minutes" else sensorKind.unit) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        val value = text.replace(',', '.').toDoubleOrNull()
        OutlinedButton(
            onClick = { value?.let { vm.addRule(address, sensorKind, sensorOp, it); text = "" } },
            enabled = value != null && (sensorOp != SensorOp.STALE || value > 0),
        ) { Text("Add alert") }
    }
}
