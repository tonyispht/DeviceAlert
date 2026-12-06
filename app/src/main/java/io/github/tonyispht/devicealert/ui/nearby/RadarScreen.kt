package io.github.tonyispht.devicealert.ui.nearby

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.core.signal.Distance
import io.github.tonyispht.devicealert.core.signal.Radar
import io.github.tonyispht.devicealert.core.signal.TrendBook
import io.github.tonyispht.devicealert.ui.common.heatColor
import io.github.tonyispht.devicealert.ui.theme.Neon

/** Radar of everything nearby. Distance is real (a guess from signal strength, in feet); direction is not. Tap a dot to lock it. */
@Composable
fun RadarScreen(viewModel: NearbyViewModel, onOpenAnalysis: (io.github.tonyispht.devicealert.scan.NearbyDevice) -> Unit, onClose: () -> Unit) {
    val container = (LocalContext.current.applicationContext as DeviceAlertApp).container
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    var range by rememberSaveable { mutableIntStateOf(60) }
    var locked by rememberSaveable { mutableStateOf<String?>(null) }
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(500); tick++ } }

    data class Dot(val address: String, val feet: Double, val x: Double, val y: Double, val strength: Float)
    val dots = remember(devices, tick) {
        devices.map {
            val smooth = container.signalLog.smooth(it.address) ?: it.rssi.toDouble()
            val feet = Distance.feet(smooth, it.txPower)
            val (x, y) = Radar.position(it.address, feet, range)
            Dot(it.address, feet, x, y, io.github.tonyispht.devicealert.core.GeigerModel.strength(smooth))
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onClose) { Text("BACK") }
            Text("RADAR · ${devices.size} devices", style = MaterialTheme.typography.titleMedium, color = Neon.Green)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Distance.RADAR_RANGES_FEET.forEach { r ->
                FilterChip(selected = range == r, onClick = { range = r }, label = { Text("$r ft") })
            }
        }
        Canvas(
            Modifier.fillMaxWidth().aspectRatio(1f).pointerInput(dots, range) {
                detectTapGestures { tap ->
                    val radius = size.width / 2f
                    val hit = dots.minByOrNull { d ->
                        val p = Offset(radius + (d.x * radius).toFloat(), radius + (d.y * radius).toFloat())
                        (p - tap).getDistance()
                    }
                    if (hit != null) {
                        val p = Offset(radius + (hit.x * radius).toFloat(), radius + (hit.y * radius).toFloat())
                        locked = if ((p - tap).getDistance() < 48.dp.toPx()) hit.address else null
                    }
                }
            },
        ) {
            val c = Offset(size.width / 2, size.height / 2)
            val radius = size.width / 2
            for (i in 1..4) drawCircle(Neon.Line.copy(alpha = 0.5f), radius * i / 4, c, style = Stroke(1.5f))
            drawLine(Neon.Line.copy(alpha = 0.4f), Offset(c.x, 0f), Offset(c.x, size.height), 1f)
            drawLine(Neon.Line.copy(alpha = 0.4f), Offset(0f, c.y), Offset(size.width, c.y), 1f)
            drawCircle(Neon.Cyan, 5f, c)
            for (d in dots) {
                val p = Offset(c.x + (d.x * radius).toFloat(), c.y + (d.y * radius).toFloat())
                val isLocked = d.address == locked
                drawCircle(heatColor(d.strength), if (isLocked) 11f else 6f, p)
                if (isLocked) drawCircle(Neon.Magenta, 20f, p, style = Stroke(3f))
            }
        }
        val target = devices.firstOrNull { it.address == locked }
        if (target != null) {
            val smooth = container.signalLog.smooth(target.address) ?: target.rssi.toDouble()
            val feet = Distance.feet(smooth, target.txPower)
            val level = container.trendBook.level(target.address)
            Text(target.name ?: target.address, style = MaterialTheme.typography.titleSmall, color = Neon.Magenta)
            Text("About ${Distance.formatBand(feet)} · ${TrendBook.arrows(level)} ${TrendBook.words(level)} · ${target.rssi} dBm", color = Neon.Cyan, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { onOpenAnalysis(target) }) { Text("ANALYSIS") }
        } else {
            Text("Tap a dot to lock it.", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
        }
        Text(
            "Distance from the middle is a guess from signal strength. Bluetooth cannot tell direction, so the angle of each dot is made up and stays fixed. Walk and watch the arrows.",
            color = Neon.TextDim, style = MaterialTheme.typography.bodySmall,
        )
    }
}
