package io.github.tonyispht.devicealert.ui.nearby

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.scan.NearbyDevice
import io.github.tonyispht.devicealert.core.signal.AdvRecords
import io.github.tonyispht.devicealert.core.signal.ByteBehavior
import io.github.tonyispht.devicealert.core.signal.Distance
import io.github.tonyispht.devicealert.core.signal.SignalSnapshot
import io.github.tonyispht.devicealert.core.signal.SignalSource
import io.github.tonyispht.devicealert.core.signal.SignalStatsCalc
import io.github.tonyispht.devicealert.core.signal.TrendBook
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.theme.Neon

/** Signal and packet analysis for one device: everything the scanner has heard from it in the last few minutes. */
@Composable
fun AnalysisScreen(device: NearbyDevice, onClose: () -> Unit) {
    val container = (LocalContext.current.applicationContext as DeviceAlertApp).container
    var now by remember { mutableLongStateOf(MonotonicClock.nowMillis()) }
    var snap by remember { mutableStateOf<SignalSnapshot?>(null) }
    LaunchedEffect(device.address) {
        container.gameRepository.record(io.github.tonyispht.devicealert.core.GameEvent.Action(io.github.tonyispht.devicealert.core.GameAction.ANALYZE))
    }
    LaunchedEffect(device.address) {
        while (true) {
            now = MonotonicClock.nowMillis()
            snap = container.signalLog.snapshot(device.address)
            kotlinx.coroutines.delay(500)
        }
    }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onClose) { Text("BACK") }
            Text(device.name ?: device.address, style = MaterialTheme.typography.titleMedium, color = Neon.Cyan, maxLines = 1)
        }
        val s = snap
        if (s == null || s.samples.isEmpty()) {
            Text("Nothing heard from this device yet. Keep the scan running.", color = Neon.TextDim)
            return@Column
        }
        val stats = SignalStatsCalc.compute(s, now, 30_000L)
        val level = container.trendBook.level(device.address)
        val feet = Distance.feet(s.smoothRssi, s.txPower ?: device.txPower)

        Panel("LINK QUALITY") {
            Text("${stats.grade}  ${stats.score}/100  ·  ${stats.stabilityWord}", style = MaterialTheme.typography.titleMedium, color = gradeColor(stats.grade))
            Meter("Strength", stats.strength)
            Meter("Stability", stats.stability)
            Meter("Freshness", stats.freshness)
            Meter("Packet rate", stats.rate)
            Dim("${s.rssi} dBm now · mean ${"%.1f".format(stats.mean)} ± ${"%.1f".format(stats.sd)} · range ${stats.low} to ${stats.high} dBm · peak ${s.peakRssi}")
            Dim("About ${Distance.formatBand(feet)} · ${TrendBook.arrows(level)} ${TrendBook.words(level)}")
            Dim("${s.packets} packets · ${"%.1f".format(s.rate(now))}/s · heard for ${(now - s.firstSeenMillis) / 1000} s")
        }

        Panel("PACKET RIBBON (last 8 s, 200 ms slices)") {
            val tape = s.tape(now, 40)
            val peak = (tape.maxOrNull() ?: 1).coerceAtLeast(1)
            Canvas(Modifier.fillMaxWidth().height(28.dp)) {
                val w = size.width / tape.size
                tape.forEachIndexed { i, n ->
                    val h = size.height * n / peak
                    drawRect(Neon.Green.copy(alpha = if (n == 0) 0.12f else 0.9f), Offset(i * w + 1f, size.height - maxOf(h, 2f)), Size(w - 2f, maxOf(h, 2f)))
                }
            }
        }

        Panel("SIGNAL TRACE (last few minutes)") {
            Canvas(Modifier.fillMaxWidth().height(90.dp)) {
                val samples = s.samples
                if (samples.size < 2) return@Canvas
                val t0 = samples.first().timeMillis
                val span = maxOf(1L, now - t0).toFloat()
                fun y(r: Int) = size.height * (1f - ((r + 100f) / 70f).coerceIn(0f, 1f))
                for (g in listOf(-90, -70, -50)) drawLine(Neon.Line.copy(alpha = 0.3f), Offset(0f, y(g)), Offset(size.width, y(g)), 1f)
                val path = Path()
                samples.forEachIndexed { i, p ->
                    val x = size.width * (p.timeMillis - t0) / span
                    if (i == 0) path.moveTo(x, y(p.rssi)) else path.lineTo(x, y(p.rssi))
                }
                drawPath(path, Neon.Cyan, style = Stroke(2f))
            }
            Dim("Grid lines at -90, -70 and -50 dBm.")
        }

        Panel("SIGNAL DISTRIBUTION (5 dBm bins, -100 to -30)") {
            Bars(SignalStatsCalc.rssiHistogram(s.samples), Neon.Magenta)
        }

        Panel("ADVERTISING INTERVAL") {
            Dim("Median ${stats.medianInterval?.let { "%.0f ms".format(it * 1000) } ?: "-"} · ${stats.kind}" + (stats.spread?.let { " · spread ±${"%.0f".format(it * 1000)} ms" } ?: ""))
            Bars(SignalStatsCalc.intervalHistogram(s.intervals), Neon.Green)
            Text(SignalStatsCalc.INTERVAL_EDGES_MS.joinToString("  ") { it.third }, fontSize = 9.sp, color = Neon.TextDim, fontFamily = FontFamily.Monospace)
        }

        if (s.lanes.size > 1 || s.lanes.keys.any { it == SignalSource.USB }) {
            Panel("WATERFALL (one lane per receiver)") {
                s.lanes.forEach { (source, list) ->
                    Dim(if (source == SignalSource.USB) "USB adapter" else "Phone Bluetooth")
                    Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                        val w = size.width / 60f
                        for (p in list) {
                            val col = 59 - ((now - p.timeMillis) / 1000L).toInt()
                            if (col in 0..59) drawRect(heat(p.rssi), Offset(col * w, 0f), Size(w, size.height))
                        }
                    }
                }
                Dim("Last 60 s, one column per second, brighter is stronger.")
            }
        }

        Panel("ADVERTISEMENT DECODER") {
            val latest = s.rawPackets.lastOrNull() ?: device.rawHex
            val behavior = AdvRecords.byteBehavior(s.rawPackets)
            val records = AdvRecords.parse(latest)
            if (records.isEmpty()) Dim("No raw advertisement data.")
            var offset = 0
            records.forEach { r ->
                Text("${r.typeName} (0x%02X)".format(r.type), color = Neon.Cyan, style = MaterialTheme.typography.labelMedium)
                Text(colored(r.data, offset + 2, behavior), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                offset += r.data.size + 2
            }
            if (behavior.isNotEmpty()) Dim("Byte colours: grey never changes, green counts up, yellow flips between a few values, magenta varies.")
            else Dim("Byte behavior needs 3 or more packets of the same length.")
        }

        Panel("HEX FEED (newest last)") {
            s.rawPackets.takeLast(8).forEach { Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Neon.TextDim) }
        }
    }
}

@Composable
private fun Panel(title: String, content: @Composable () -> Unit) {
    NeonPanel(Modifier.fillMaxWidth(), accent = Neon.Cyan) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = Neon.Cyan)
            content()
        }
    }
}

@Composable
private fun Dim(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)

@Composable
private fun Meter(label: String, value: Double) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 4.dp).then(Modifier), color = Neon.TextDim)
        Canvas(Modifier.weight(1f).height(6.dp)) {
            drawRect(Neon.Line.copy(alpha = 0.35f))
            drawRect(Neon.Green, size = Size(size.width * value.toFloat().coerceIn(0f, 1f), size.height))
        }
    }
}

@Composable
private fun Bars(counts: IntArray, color: Color) {
    val peak = (counts.maxOrNull() ?: 1).coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().height(44.dp)) {
        val w = size.width / counts.size
        counts.forEachIndexed { i, n ->
            val h = size.height * n / peak
            drawRect(color.copy(alpha = if (n == 0) 0.15f else 0.9f), Offset(i * w + 2f, size.height - maxOf(h, 2f)), Size(w - 4f, maxOf(h, 2f)))
        }
    }
}

private fun gradeColor(grade: String): Color = when (grade) {
    "A" -> Neon.Green
    "B" -> Neon.Cyan
    "C" -> Color(0xFFFFD166)
    else -> Neon.Red
}

private fun heat(rssi: Int): Color {
    val f = ((rssi + 100) / 70f).coerceIn(0f, 1f)
    return Neon.Green.copy(alpha = 0.15f + 0.85f * f)
}

private fun colored(data: ByteArray, start: Int, behavior: List<ByteBehavior>): AnnotatedString = buildAnnotatedString {
    data.forEachIndexed { i, b ->
        // behavior is indexed over the whole advertisement; positions of this record start after its length and type bytes
        val kind = behavior.getOrNull(start + i)
        val color = when (kind) {
            ByteBehavior.STATIC, null -> Color(0xFF8FB8A3)
            ByteBehavior.COUNTER -> Color(0xFF39FF14)
            ByteBehavior.STATE -> Color(0xFFFFD166)
            ByteBehavior.VARYING -> Color(0xFFFF2BD6)
        }
        withStyle(SpanStyle(color = color)) { append("%02x ".format(b)) }
    }
}
