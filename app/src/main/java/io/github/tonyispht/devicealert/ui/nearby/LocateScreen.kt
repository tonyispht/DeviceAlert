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
import androidx.compose.material3.FilterChip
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
import io.github.tonyispht.devicealert.core.AppleGrouping
import io.github.tonyispht.devicealert.core.FollowDevice
import io.github.tonyispht.devicealert.core.GeigerModel
import io.github.tonyispht.devicealert.core.HeadingSectors
import io.github.tonyispht.devicealert.core.LocateRange
import io.github.tonyispht.devicealert.core.RssiSmoother
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.scan.NearbyDevice
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.common.NeonTopBar
import io.github.tonyispht.devicealert.ui.common.heatColor
import io.github.tonyispht.devicealert.ui.theme.Neon
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.annotation.SuppressLint
import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.runtime.rememberCoroutineScope
import io.github.tonyispht.devicealert.core.TrackMap
import io.github.tonyispht.devicealert.core.TrackPoint
import io.github.tonyispht.devicealert.scan.RingResult
import io.github.tonyispht.devicealert.scan.RingSession

/** Geiger counter style finder: clicks get faster and the needle climbs as the device gets closer. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocateScreen(viewModel: NearbyViewModel, target: NearbyDevice, onClose: () -> Unit) {
    val context = LocalContext.current
    val allNames by viewModel.names.collectAsStateWithLifecycle()
    val customName = allNames.find(target.address, target.name)?.name
    var followed by remember { mutableStateOf(target.address) }
    var followNote by remember { mutableStateOf(false) }
    val live by remember(followed) { viewModel.live(followed) }.collectAsStateWithLifecycle(initialValue = target)
    val smoother = remember { RssiSmoother().also { it.reset(target.rssi) } }
    var smoothed by remember { mutableDoubleStateOf(target.rssi.toDouble()) }
    var lastSeen by remember { mutableStateOf(target.lastSeenMillis) }
    var muted by rememberSaveable { mutableStateOf(false) }
    var pulses by rememberSaveable { mutableStateOf(false) }
    var keepOn by rememberSaveable { mutableStateOf(true) }
    var compass by rememberSaveable { mutableStateOf(false) }
    var rangeName by rememberSaveable { mutableStateOf(LocateRange.NORMAL.name) }
    val range = LocateRange.valueOf(rangeName)
    var peak by remember { mutableStateOf<Double?>(null) }
    val history = remember { mutableStateListOf<Float>() } // smoothed dBm, one per quarter second
    val sectors = remember { HeadingSectors() }
    var heading by remember { mutableStateOf<Float?>(null) }
    var walk by rememberSaveable { mutableStateOf(false) }
    val track = remember { mutableStateListOf<TrackPoint>() }
    var here by remember { mutableStateOf<TrackPoint?>(null) }
    var walkNote by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    androidx.compose.runtime.LaunchedEffect(target.address) {
        (context.applicationContext as io.github.tonyispht.devicealert.DeviceAlertApp).container.gameRepository.record(io.github.tonyispht.devicealert.core.GameEvent.Action(io.github.tonyispht.devicealert.core.GameAction.LOCATE))
    }
    val ring = remember { RingSession(context) }
    var ringing by remember { mutableStateOf(false) }
    var ringBusy by remember { mutableStateOf(false) }
    var ringNote by remember { mutableStateOf<String?>(null) }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) { walk = false; walkNote = "Location permission is needed to draw the walk." }
    }
    DisposableEffect(Unit) {
        onDispose { kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { ring.stop() } }
    }

    LaunchedEffect(live) {
        live?.let {
            smoothed = smoother.add(it.rssi)
            lastSeen = it.lastSeenMillis
            if (peak == null || smoothed > peak!!) peak = smoothed
            heading?.let { h -> sectors.record(h, smoothed) }
        }
    }
    val now by produceState(MonotonicClock.nowMillis()) {
        while (true) {
            delay(500)
            value = MonotonicClock.nowMillis()
        }
    }
    val lost = now - lastSeen > GeigerModel.LOST_AFTER_MILLIS
    val strength = if (lost) 0f else range.strength(smoothed)

    // An Apple device that changes its random address looks like a lost signal: look for the same kind appearing nearby.
    LaunchedEffect(lost, followed) {
        if (!lost) return@LaunchedEffect
        val (title, isApple) = viewModel.identityOf(live ?: target)
        if (!isApple || !AppleGrouping.isRandomAddress(followed)) return@LaunchedEffect
        val lostSince = lastSeen
        while (true) {
            delay(1_000)
            val pick = FollowDevice.pick(title, smoothed, lostSince, viewModel.followCandidates().filter { it.address != followed })
            if (pick != null) {
                followed = pick.address
                smoother.reset(pick.rssi)
                smoothed = pick.rssi.toDouble()
                lastSeen = MonotonicClock.nowMillis()
                followNote = true
                return@LaunchedEffect
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(250)
            history.add(smoothed.toFloat())
            if (history.size > 240) history.removeAt(0)
        }
    }

    // GPS fixes for the walk map. Each fix is stored with the current smoothed signal.
    val currentSmoothed by rememberUpdatedState(smoothed)
    val currentLost by rememberUpdatedState(lost)
    DisposableEffect(walk) {
        val manager = context.getSystemService(LocationManager::class.java)
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (currentLost) return
                val p = TrackPoint(location.latitude, location.longitude, currentSmoothed)
                here = p
                val acc = if (location.hasAccuracy()) location.accuracy else null
                if (TrackMap.shouldAdd(track.lastOrNull(), p, acc)) {
                    track.add(p)
                    if (track.size > TrackMap.MAX_POINTS) track.removeAt(0)
                }
            }
            @Deprecated("Needed below API 30") override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }
        var started = false
        if (walk) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            } else {
                started = startGps(manager, listener)
                walkNote = if (started) null else "GPS is off. Turn on Location in the phone's quick settings."
            }
        }
        onDispose { if (started) manager.removeUpdates(listener) }
    }

    // Phone heading for the compass walk.
    DisposableEffect(compass || walk) {
        val manager = context.getSystemService(SensorManager::class.java)
        val sensor = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val listener = object : SensorEventListener {
            private val rotation = FloatArray(9)
            private val orientation = FloatArray(3)
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rotation, event.values)
                SensorManager.getOrientation(rotation, orientation)
                heading = ((Math.toDegrees(orientation[0].toDouble()).toFloat()) + 360f) % 360f
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if ((compass || walk) && sensor != null) manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { manager.unregisterListener(listener) }
    }

    // Keep the screen on while searching (can be switched off).
    val view = LocalView.current
    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }

    val vibrator = remember { context.getSystemService(VibratorManager::class.java).defaultVibrator }
    val currentPulses by rememberUpdatedState(pulses)
    val sound = remember { GeigerSound(context) }
    DisposableEffect(Unit) { onDispose { sound.release(); vibrator.cancel() } }
    val flash = remember { Animatable(0f) }
    val currentStrength by rememberUpdatedState(strength)
    val currentMuted by rememberUpdatedState(muted)
    LaunchedEffect(Unit) {
        while (true) {
            val rate = GeigerModel.clicksPerSecond(currentStrength)
            delay(GeigerModel.intervalMillis(rate, Random.nextFloat().coerceAtLeast(0.0001f)))
            if (!currentMuted) sound.click(currentStrength)
            if (currentPulses && currentStrength > 0f) {
                val ms = (12 + 28 * currentStrength).toLong()
                val amp = (70 + 185 * currentStrength).toInt().coerceIn(1, 255)
                runCatching { vibrator.vibrate(VibrationEffect.createOneShot(ms, amp)) }
            }
            launch {
                flash.snapTo(1f)
                flash.animateTo(0f, tween(220))
            }
        }
    }

    val color = heatColor(strength)
    val trend = GeigerModel.trend(history.map { range.strength(it.toDouble()) })
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        NeonTopBar(
            title = { Text(stringResource(R.string.locate_title)) },
            navigationIcon = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_back)) } },
        )
        Column(
            Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                customName ?: target.name ?: stringResource(R.string.nearby_device_unnamed),
                style = MaterialTheme.typography.titleMedium,
                color = Neon.Green,
            )
            Text(target.address, style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)

            NeonPanel(Modifier.fillMaxWidth().weight(1f), accent = color) {
                Canvas(Modifier.fillMaxSize().padding(8.dp)) {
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

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { muted = !muted }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(if (muted) R.string.locate_unmute else R.string.locate_mute))
                }
                OutlinedButton(
                    onClick = {
                        if (ringBusy) return@OutlinedButton
                        scope.launch {
                            ringBusy = true
                            if (ringing) {
                                ring.stop()
                                ringing = false
                                ringNote = null
                            } else {
                                ringNote = "Connecting…"
                                when (val r = ring.start(followed)) {
                                    is RingResult.Ringing -> { ringing = true; ringNote = "Ringing. Tap again to stop." }
                                    is RingResult.Unsupported -> ringNote = r.reason
                                    is RingResult.Failed -> ringNote = r.reason
                                }
                            }
                            ringBusy = false
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(if (ringing) R.string.locate_ring_stop else R.string.locate_ring)) }
                OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.locate_done)) }
            }
            ringNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Neon.Cyan, textAlign = TextAlign.Center) }

            if (followNote) {
                Text(stringResource(R.string.locate_followed), style = MaterialTheme.typography.bodySmall, color = Neon.Cyan, textAlign = TextAlign.Center)
            }

            // Last minute of smoothed readings, with the peak marked. Newest on the right.
            Text(
                stringResource(R.string.locate_graph_title) + (peak?.let { "  ·  " + stringResource(R.string.locate_peak, it.toInt()) } ?: ""),
                style = MaterialTheme.typography.labelMedium,
                color = Neon.TextDim,
            )
            if (!compass && !walk) Canvas(Modifier.fillMaxWidth().height(60.dp)) {
                drawRect(Neon.Line.copy(alpha = 0.25f), style = Stroke(1.dp.toPx()))
                for (q in 1..3) {
                    val y = size.height * q / 4f
                    drawLine(Neon.Line.copy(alpha = 0.18f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                }
                fun yFor(dbm: Float) = size.height - 4.dp.toPx() - (size.height - 8.dp.toPx()) * range.strength(dbm.toDouble())
                if (history.size > 1) {
                    val path = Path()
                    history.forEachIndexed { i, v ->
                        val x = size.width * i / 239f
                        if (i == 0) path.moveTo(x, yFor(v)) else path.lineTo(x, yFor(v))
                    }
                    drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                    val top = history.indices.maxByOrNull { history[it] }
                    if (top != null) {
                        val x = size.width * top / 239f
                        drawCircle(Neon.Text, 4.dp.toPx(), Offset(x, yFor(history[top])), style = Stroke(2.dp.toPx()))
                    }
                }
            }

            // Walk map: the GPS track coloured by signal, with the strongest spot marked.
            if (walk) {
                val best = TrackMap.strongestSpot(track)
                Canvas(Modifier.fillMaxWidth().height(130.dp)) {
                    drawRect(Neon.Line.copy(alpha = 0.25f), style = Stroke(1.dp.toPx()))
                    val all = track.toList() + listOfNotNull(best, here)
                    val pos = TrackMap.layout(all, size.width.toDouble(), size.height.toDouble(), 14.dp.toPx().toDouble())
                    val n = track.size
                    for (i in 1 until n) {
                        drawLine(
                            heatColor(range.strength(track[i].rssi)),
                            Offset(pos[i - 1].first.toFloat(), pos[i - 1].second.toFloat()),
                            Offset(pos[i].first.toFloat(), pos[i].second.toFloat()),
                            4.dp.toPx(), cap = StrokeCap.Round,
                        )
                    }
                    var idx = n
                    if (best != null) {
                        val b = pos[idx++]
                        drawCircle(Neon.Green, 9.dp.toPx(), Offset(b.first.toFloat(), b.second.toFloat()), style = Stroke(3.dp.toPx()))
                    }
                    if (here != null) {
                        val h = pos[idx]
                        val c = Offset(h.first.toFloat(), h.second.toFloat())
                        drawCircle(Neon.Text, 5.dp.toPx(), c)
                        heading?.let { hd ->
                            val a = Math.toRadians(hd.toDouble() - 90.0)
                            drawLine(Neon.Text, c, Offset(c.x + (cos(a) * 16.dp.toPx()).toFloat(), c.y + (sin(a) * 16.dp.toPx()).toFloat()), 2.dp.toPx())
                        }
                    }
                }
                val best2 = TrackMap.strongestSpot(track)
                val h2 = here
                Text(
                    walkNote ?: if (best2 != null && h2 != null) {
                        val (m, bearing) = TrackMap.distanceAndBearing(h2, best2)
                        "Strongest spot so far: ${io.github.tonyispht.devicealert.core.signal.Distance.format(io.github.tonyispht.devicealert.core.signal.Distance.metersToFeet(m))} ${TrackMap.compassName(bearing)} of you (${best2.rssi.toInt()} dBm). North is up."
                    } else stringResource(R.string.locate_walk_wait),
                    style = MaterialTheme.typography.bodySmall, color = Neon.Green, modifier = Modifier.fillMaxWidth(),
                )
            }

            // Compass walk: turn slowly on the spot; the longest bar is the direction with the strongest signal.
            if (compass) {
                val bestHeading = sectors.bestHeading()
                Canvas(Modifier.fillMaxWidth().height(130.dp)) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val radius = min(size.width, size.height) / 2f - 8.dp.toPx()
                    drawCircle(Neon.Line.copy(alpha = 0.4f), radius, c, style = Stroke(1.dp.toPx()))
                    for (i in 0 until sectors.count) {
                        val v = sectors.valueAt(i) ?: continue
                        val len = radius * (0.15f + 0.85f * range.strength(v))
                        val mid = Math.toRadians((i + 0.5) * 360.0 / sectors.count - 90.0)
                        val isBest = bestHeading != null && sectors.sector(bestHeading) == i
                        drawLine(
                            if (isBest) Neon.Green else color.copy(alpha = 0.7f),
                            c,
                            Offset(c.x + (cos(mid) * len).toFloat(), c.y + (sin(mid) * len).toFloat()),
                            (if (isBest) 9.dp else 6.dp).toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                    heading?.let { h ->
                        // Where the top of the phone points now.
                        val a = Math.toRadians(h.toDouble() - 90.0)
                        drawLine(Neon.Text, c, Offset(c.x + (cos(a) * radius).toFloat(), c.y + (sin(a) * radius).toFloat()), 2.dp.toPx())
                    }
                    drawCircle(Neon.Text, 4.dp.toPx(), c)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        bestHeading?.let { stringResource(R.string.locate_compass_best, it.toInt(), compassName(it)) } ?: stringResource(R.string.locate_compass_wait),
                        style = MaterialTheme.typography.bodySmall,
                        color = Neon.Green,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { sectors.reset() }) { Text(stringResource(R.string.locate_compass_reset)) }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                LocateRange.entries.forEach { r ->
                    FilterChip(selected = range == r, onClick = { rangeName = r.name }, label = { Text(r.label) })
                }
                FilterChip(selected = pulses, onClick = { pulses = !pulses }, label = { Text(stringResource(R.string.locate_pulses)) })
                FilterChip(selected = compass, onClick = { compass = !compass; if (compass) walk = false }, label = { Text(stringResource(R.string.locate_compass)) })
                FilterChip(selected = walk, onClick = { walk = !walk; if (walk) { compass = false; walkNote = null } }, label = { Text(stringResource(R.string.locate_walk)) })
                FilterChip(selected = keepOn, onClick = { keepOn = !keepOn }, label = { Text(stringResource(R.string.locate_keep_on)) })
            }

        }
    }
}

private fun compassName(degrees: Float): String =
    listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[(((degrees % 360f) + 22.5f) / 45f).toInt() % 8]


/** Starts GPS updates once a second. False when no GPS provider is available or on. */
@SuppressLint("MissingPermission")
private fun startGps(manager: LocationManager, listener: LocationListener): Boolean {
    if (!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) return false
    return runCatching { manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, listener, Looper.getMainLooper()) }.isSuccess
}
