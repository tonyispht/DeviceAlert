package io.github.tonyispht.devicealert.ui.nearby

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.GeigerModel
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.scan.NearbyDevice
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.common.NeonTopBar
import io.github.tonyispht.devicealert.ui.common.heatColor
import io.github.tonyispht.devicealert.ui.theme.Neon
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Geiger counter style finder: clicks get faster and the needle climbs as the device gets closer. */
@Composable
fun LocateScreen(viewModel: NearbyViewModel, target: NearbyDevice, onClose: () -> Unit) {
    val context = LocalContext.current
    val allNames by viewModel.names.collectAsStateWithLifecycle()
    val customName = allNames.find(target.address, target.name)?.name
    val live by remember(target.address) { viewModel.live(target.address) }.collectAsStateWithLifecycle(initialValue = target)
    var smoothed by remember { mutableDoubleStateOf(target.rssi.toDouble()) }
    var lastSeen by remember { mutableStateOf(target.lastSeenMillis) }
    var muted by rememberSaveable { mutableStateOf(false) }
    val history = remember { mutableStateListOf<Float>() }

    LaunchedEffect(live) {
        live?.let {
            smoothed = GeigerModel.smooth(smoothed, it.rssi)
            lastSeen = it.lastSeenMillis
        }
    }
    val now by produceState(MonotonicClock.nowMillis()) {
        while (true) {
            delay(500)
            value = MonotonicClock.nowMillis()
        }
    }
    val lost = now - lastSeen > GeigerModel.LOST_AFTER_MILLIS
    val strength = if (lost) 0f else GeigerModel.strength(smoothed)

    LaunchedEffect(Unit) {
        while (true) {
            delay(250)
            history.add(strength)
            if (history.size > 80) history.removeAt(0)
        }
    }

    // Keep the screen on while searching.
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val sound = remember { GeigerSound(context) }
    DisposableEffect(Unit) { onDispose { sound.release() } }
    val flash = remember { Animatable(0f) }
    val currentStrength by rememberUpdatedState(strength)
    val currentMuted by rememberUpdatedState(muted)
    LaunchedEffect(Unit) {
        while (true) {
            val rate = GeigerModel.clicksPerSecond(currentStrength)
            delay(GeigerModel.intervalMillis(rate, Random.nextFloat().coerceAtLeast(0.0001f)))
            if (!currentMuted) sound.click(currentStrength)
            launch {
                flash.snapTo(1f)
                flash.animateTo(0f, tween(220))
            }
        }
    }

    val color = heatColor(strength)
    val trend = GeigerModel.trend(history)
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        NeonTopBar(
            title = { Text(stringResource(R.string.locate_title)) },
            navigationIcon = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_back)) } },
        )
        Column(
            Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                customName ?: target.name ?: stringResource(R.string.nearby_device_unnamed),
                style = MaterialTheme.typography.titleMedium,
                color = Neon.Green,
            )
            Text(target.address, style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)

            NeonPanel(Modifier.fillMaxWidth(), accent = color) {
                Canvas(Modifier.fillMaxWidth().height(210.dp).padding(8.dp)) {
                    val cx = size.width / 2f
                    val cy = size.height - 10.dp.toPx()
                    val r = min(size.width / 2f - 14.dp.toPx(), size.height - 30.dp.toPx())
                    val f = flash.value
                    // Click ring.
                    drawCircle(
                        color.copy(alpha = f * 0.55f),
                        radius = r * (0.30f + 0.70f * (1f - f)),
                        center = Offset(cx, cy),
                        style = Stroke(3.dp.toPx()),
                    )
                    val arcTopLeft = Offset(cx - r, cy - r)
                    val arcSize = Size(r * 2, r * 2)
                    drawArc(Neon.Line.copy(alpha = 0.45f), 180f, 180f, false, arcTopLeft, arcSize, style = Stroke(14.dp.toPx(), cap = StrokeCap.Butt))
                    drawArc(color, 180f, 180f * strength, false, arcTopLeft, arcSize, style = Stroke(14.dp.toPx(), cap = StrokeCap.Butt))
                    for (i in 0..10) {
                        val a = Math.toRadians(180.0 + 18.0 * i)
                        val inner = r - 24.dp.toPx()
                        val outer = r - (if (i % 5 == 0) 36.dp.toPx() else 30.dp.toPx())
                        drawLine(
                            Neon.TextDim,
                            Offset(cx + (cos(a) * inner).toFloat(), cy + (sin(a) * inner).toFloat()),
                            Offset(cx + (cos(a) * outer).toFloat(), cy + (sin(a) * outer).toFloat()),
                            2.dp.toPx(),
                        )
                    }
                    // Needle trembles like a real counter, harder on each click.
                    val jitter = (Random.nextFloat() - 0.5f) * (2f + 12f * f)
                    val angle = Math.toRadians((180f + 180f * strength + jitter).toDouble().coerceIn(176.0, 364.0))
                    drawLine(
                        Neon.Text,
                        Offset(cx, cy),
                        Offset(cx + (cos(angle) * (r - 6.dp.toPx())).toFloat(), cy + (sin(angle) * (r - 6.dp.toPx())).toFloat()),
                        3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawCircle(color, 7.dp.toPx(), Offset(cx, cy))
                }
            }

            if (lost) {
                Text(stringResource(R.string.locate_lost), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.locate_lost_hint), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim, textAlign = TextAlign.Center)
            } else {
                Text(
                    stringResource(heatLabel(GeigerModel.heat(strength))).uppercase(),
                    style = MaterialTheme.typography.headlineSmall,
                    color = color,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "${smoothed.toInt()} dBm · " + stringResource(
                        when {
                            trend > 0.04f -> R.string.locate_warmer
                            trend < -0.04f -> R.string.locate_colder
                            else -> R.string.locate_steady
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            // Recent readings, newest on the right.
            Canvas(Modifier.fillMaxWidth().height(46.dp)) {
                drawRect(Neon.Line.copy(alpha = 0.25f), style = Stroke(1.dp.toPx()))
                if (history.size > 1) {
                    val path = Path()
                    history.forEachIndexed { i, v ->
                        val x = size.width * i / 79f
                        val y = size.height - 3.dp.toPx() - (size.height - 6.dp.toPx()) * v
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { muted = !muted }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(if (muted) R.string.locate_unmute else R.string.locate_mute))
                }
                OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.locate_done)) }
            }
            Text(stringResource(R.string.locate_tip), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
        }
    }
}
