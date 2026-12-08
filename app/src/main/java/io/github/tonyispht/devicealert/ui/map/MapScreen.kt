package io.github.tonyispht.devicealert.ui.map

import android.content.Intent
import android.location.LocationManager
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.core.DeviceNames
import io.github.tonyispht.devicealert.core.MapMath
import io.github.tonyispht.devicealert.core.follow.FollowPoint
import io.github.tonyispht.devicealert.core.signal.Fingerprint
import io.github.tonyispht.devicealert.data.SpotEntity
import io.github.tonyispht.devicealert.scan.ScanSupport
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.theme.Neon
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow

private const val MIN_ZOOM = 2f
private const val MAX_ZOOM = 19f
private const val SHOWN_SPOTS = 5_000

/** Where devices were heard. With [address], every spot for that device; without, each device where it was strongest. */
@Composable
fun MapScreen(address: String?, onDevice: (String?) -> Unit, onClose: () -> Unit, startReplay: Boolean = false) {
    val context = LocalContext.current
    val container = (context.applicationContext as DeviceAlertApp).container
    val scope = rememberCoroutineScope()
    val settings by container.settingsRepository.settings.collectAsState(initial = null)
    val names by container.deviceNameRepository.names.collectAsState(initial = DeviceNames())
    val flow = remember(address) {
        if (address == null) container.spotDao.observeRecent(SHOWN_SPOTS) else container.spotDao.observeFor(address)
    }
    val all by flow.collectAsState(initial = emptyList())
    val fix by container.spotLogger.fix.collectAsState()
    var hideChanging by remember { mutableStateOf(true) }
    val spots = remember(all, hideChanging, address) {
        if (address != null) all
        else all.filter { !hideChanging || !Fingerprint.looksRotating(it.address) }
            .groupBy { it.address }.map { (_, rows) -> rows.maxBy { it.rssi } }
    }

    fun title(s: SpotEntity) = names.find(s.address, s.name)?.name ?: s.name ?: s.address

    // Replay: the places this device was with you, in time order. Follower memory keeps revisits; spots are the fallback.
    val followed by container.followController.records.collectAsState()
    val trail = remember(address, followed, all) {
        if (address == null) emptyList() else {
            val record = followed.filter { it.address.equals(address, ignoreCase = true) }.maxByOrNull { it.points.size }
            record?.points?.takeIf { it.size >= 2 }
                ?: all.sortedBy { it.firstMillis }.map { FollowPoint(it.firstMillis, it.lat, it.lon) }
        }
    }
    var replaying by remember(address) { mutableStateOf(startReplay) }
    var playing by remember(address) { mutableStateOf(startReplay) }
    var step by remember(address) { mutableIntStateOf(0) }
    LaunchedEffect(playing, trail.size) {
        while (playing && trail.size >= 2) {
            kotlinx.coroutines.delay(600)
            if (step >= trail.lastIndex) playing = false else step++
        }
    }

    var size by remember { mutableStateOf(IntSize.Zero) }
    var centerX by remember(address) { mutableDoubleStateOf(MapMath.worldX(-98.0)) }
    var centerY by remember(address) { mutableDoubleStateOf(MapMath.worldY(39.0)) }
    var zoom by remember(address) { mutableFloatStateOf(3f) }
    var framed by remember(address) { mutableStateOf(false) }
    var picked by remember(address) { mutableStateOf(emptyList<SpotEntity>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val density = LocalDensity.current.density
    val tilePx = 256f * density.coerceAtMost(2.5f)

    // Frame the spots (or where we are) the first time there is something to show.
    LaunchedEffect(spots.isNotEmpty(), trail.isNotEmpty(), fix != null, size) {
        if (framed || size.width == 0) return@LaunchedEffect
        if (spots.isNotEmpty() || trail.isNotEmpty()) {
            val xs = spots.map { MapMath.worldX(it.lon) } + trail.map { MapMath.worldX(it.lon) }
            val ys = spots.map { MapMath.worldY(it.lat) } + trail.map { MapMath.worldY(it.lat) }
            centerX = (xs.min() + xs.max()) / 2
            centerY = (ys.min() + ys.max()) / 2
            val wide = (xs.max() - xs.min()).coerceAtLeast(1e-6)
            val tall = (ys.max() - ys.min()).coerceAtLeast(1e-6)
            val fit = minOf(size.width * 0.8 / (wide * tilePx), size.height * 0.8 / (tall * tilePx))
            zoom = log2(fit.toFloat()).coerceIn(MIN_ZOOM, 17f)
            framed = true
        } else {
            fix?.let {
                centerX = MapMath.worldX(it.longitude)
                centerY = MapMath.worldY(it.latitude)
                zoom = 16f
            }
        }
    }

    val streets = settings?.mapStreets == true
    val store = remember { TileStore(context) }
    val tiles = remember { mutableStateMapOf<TileId, ImageBitmap>() }
    val world = tilePx * 2.0.pow(zoom.toDouble())
    val level = floor(zoom).toInt()
    val across = 1 shl level
    val perTile = world / across
    val left = centerX * world - size.width / 2.0
    val top = centerY * world - size.height / 2.0
    val visible = if (!streets || size.width == 0) emptyList() else {
        val xs = floor(left / perTile).toInt()..floor((left + size.width) / perTile).toInt()
        val ys = floor(top / perTile).toInt().coerceAtLeast(0)..floor((top + size.height) / perTile).toInt().coerceAtMost(across - 1)
        xs.flatMap { x -> ys.map { y -> TileId(level, ((x % across) + across) % across, y) to Offset((x * perTile - left).toFloat(), (y * perTile - top).toFloat()) } }
    }
    val wanted = visible.map { it.first }
    LaunchedEffect(wanted) {
        // Wait for the gesture to settle, so a pinch does not ask for every zoom level on the way.
        kotlinx.coroutines.delay(250)
        tiles.keys.retainAll(wanted.toSet())
        wanted.forEach { id -> if (id !in tiles) launch { store.load(id)?.let { tiles[id] = it } } }
    }

    fun screen(lat: Double, lon: Double) =
        Offset((MapMath.worldX(lon) * world - left).toFloat(), (MapMath.worldY(lat) * world - top).toFloat())

    val points = rememberUpdatedState(spots.map { it to screen(it.lat, it.lon) })

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onClose) { Text("BACK") }
            Text(
                if (address == null) "MAP · ${spots.size} devices" else (spots.firstOrNull()?.let { title(it) } ?: address) + " · ${spots.size} spots",
                style = MaterialTheme.typography.titleMedium, color = Neon.Green, modifier = Modifier.weight(1f), maxLines = 1,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val s = settings
            FilterChip(
                selected = s?.locationLog == true,
                onClick = { if (s != null) scope.launch { container.settingsRepository.setLocationLog(!s.locationLog) } },
                label = { Text("Record") },
            )
            FilterChip(selected = streets, onClick = { scope.launch { container.settingsRepository.setMapStreets(!streets) } }, label = { Text("Streets") })
            if (address == null) FilterChip(selected = hideChanging, onClick = { hideChanging = !hideChanging }, label = { Text("Hide changing") })
            else FilterChip(selected = false, onClick = { onDevice(null) }, label = { Text("All devices") })
        }
        val note = when {
            settings?.locationLog == false -> "Recording is off. Turn on Record to note where devices are heard from now on."
            settings?.locationLog != true -> null
            !ScanSupport.hasFineLocation(context) -> "Precise location is not allowed. Allow it from the Home checklist."
            context.getSystemService(LocationManager::class.java)?.isLocationEnabled == false -> "Location is switched off on this phone."
            spots.isEmpty() -> "No spots yet. They are noted while monitoring is on or the main list is open, once GPS has a fix."
            else -> null
        }
        if (note != null) Text(note, color = Neon.Magenta, style = MaterialTheme.typography.bodySmall)
        Box(
            Modifier.fillMaxWidth().weight(1f).clipToBounds().onSizeChanged { size = it }
                .pointerInput(address) {
                    detectTransformGestures { centroid, pan, gestureZoom, _ ->
                        framed = true
                        val before = tilePx * 2.0.pow(zoom.toDouble())
                        val next = (zoom + log2(gestureZoom)).coerceIn(MIN_ZOOM, MAX_ZOOM)
                        val after = tilePx * 2.0.pow(next.toDouble())
                        // Keep the ground under the fingers in place.
                        val dx = centroid.x - this.size.width / 2.0
                        val dy = centroid.y - this.size.height / 2.0
                        centerX += (dx - pan.x) / before - dx / after
                        centerY = (centerY + (dy - pan.y) / before - dy / after).coerceIn(0.0, 1.0)
                        zoom = next
                    }
                }
                .pointerInput(address) {
                    detectTapGestures { tap ->
                        val reach = 22.dp.toPx()
                        picked = points.value.filter { (it.second - tap).getDistance() <= reach }
                            .sortedBy { (it.second - tap).getDistance() }.map { it.first }.take(12)
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                if (streets) {
                    visible.forEach { (id, at) ->
                        tiles[id]?.let {
                            drawImage(it, dstOffset = IntOffset(at.x.toInt(), at.y.toInt()), dstSize = IntSize(perTile.toInt() + 1, perTile.toInt() + 1))
                        }
                    }
                } else {
                    var x = 0f
                    while (x < this.size.width) { drawLine(Neon.Cyan.copy(alpha = 0.15f), Offset(x, 0f), Offset(x, this.size.height)); x += 64.dp.toPx() }
                    var y = 0f
                    while (y < this.size.height) { drawLine(Neon.Cyan.copy(alpha = 0.15f), Offset(0f, y), Offset(this.size.width, y)); y += 64.dp.toPx() }
                }
                val best = if (address != null) spots.maxByOrNull { it.rssi } else null
                points.value.forEach { (spot, at) ->
                    val color = when {
                        spot.rssi >= -60 -> Color(0xFFE0003C)
                        spot.rssi >= -75 -> Color(0xFFB000E0)
                        else -> Color(0xFF0060E0)
                    }
                    drawCircle(Color.Black, 7.dp.toPx(), at)
                    drawCircle(color, 5.dp.toPx(), at)
                    if (spot == best) drawCircle(color, 13.dp.toPx(), at, style = Stroke(3.dp.toPx()))
                }
                if (replaying && trail.isNotEmpty()) {
                    val shown = trail.take(step.coerceIn(0, trail.lastIndex) + 1).map { screen(it.lat, it.lon) }
                    shown.zipWithNext().forEach { (a, b) -> drawLine(Color.Black, a, b, 6.dp.toPx()); drawLine(Color(0xFFFFE600), a, b, 3.dp.toPx()) }
                    drawCircle(Color.Black, 11.dp.toPx(), shown.last())
                    drawCircle(Color(0xFFFFE600), 8.dp.toPx(), shown.last())
                }
                fix?.let {
                    val at = screen(it.latitude, it.longitude)
                    drawCircle(Color.White, 9.dp.toPx(), at)
                    drawCircle(Color(0xFF00A040), 6.dp.toPx(), at)
                }
            }
            val feetPerPixel = MapMath.worldFeet(MapMath.latOf(centerY)) / world
            val (feet, label) = MapMath.scaleBar(feetPerPixel * 100 * density)
            Column(Modifier.align(Alignment.BottomStart).padding(6.dp)) {
                Text(label, color = if (streets) Color.Black else Neon.Cyan, style = MaterialTheme.typography.labelSmall)
                Canvas(Modifier.padding(top = 2.dp)) {
                    drawLine(if (streets) Color.Black else Neon.Cyan, Offset.Zero, Offset((feet / feetPerPixel).toFloat(), 0f), 3.dp.toPx())
                }
            }
            if (streets) {
                Text(
                    "© OpenStreetMap contributors",
                    color = Color.Black, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).clickable {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/copyright"))) }
                    },
                )
            }
        }
        if (address != null && trail.size >= 2) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    if (playing) playing = false else {
                        if (!replaying || step >= trail.lastIndex) step = 0
                        replaying = true
                        playing = true
                    }
                }) { Text(if (playing) "PAUSE" else "REPLAY") }
                if (replaying) {
                    Slider(
                        value = step.coerceIn(0, trail.lastIndex).toFloat(),
                        onValueChange = { playing = false; step = it.toInt() },
                        valueRange = 0f..trail.lastIndex.toFloat(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (replaying) {
                Text(
                    "With you here: " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                        .format(Date(trail[step.coerceIn(0, trail.lastIndex)].timeMillis)) + " · point ${step.coerceIn(0, trail.lastIndex) + 1} of ${trail.size}",
                    color = Neon.Cyan, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (picked.isEmpty()) {
            Text(
                "A dot is where your phone was when it heard the device, not exactly where the device is. Red is a strong signal, blue a weak one.",
                color = Neon.TextDim, style = MaterialTheme.typography.bodySmall,
            )
            if (spots.isNotEmpty()) {
                TextButton(onClick = { confirmDelete = true }) { Text(if (address == null) "Delete all locations" else "Delete this device's locations") }
            }
        } else {
            val fmt = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                picked.forEach { s ->
                    NeonPanel(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(8.dp)) {
                            Text(title(s), style = MaterialTheme.typography.titleSmall)
                            Text("${s.rssi} dBm · ${fmt.format(Date(s.lastMillis))}", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (address == null) TextButton(onClick = { onDevice(s.address) }) { Text("All its spots") }
                                TextButton(onClick = {
                                    val label = Uri.encode(title(s).replace("(", "").replace(")", ""))
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${s.lat},${s.lon}?q=${s.lat},${s.lon}($label)")))
                                    }
                                }) { Text("Open in Maps") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete locations?") },
            text = { Text("This cannot be undone. The devices themselves are kept.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    picked = emptyList()
                    container.followController.forgetPositions(address)
                    scope.launch { if (address == null) container.spotDao.clear() else container.spotDao.deleteFor(address) }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}
