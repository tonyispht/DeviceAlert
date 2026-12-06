package io.github.tonyispht.devicealert.ui.nearby

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tonyispht.devicealert.core.AppleGrouping
import io.github.tonyispht.devicealert.core.TrackerWatch
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentity
import io.github.tonyispht.devicealert.scan.GattReader
import io.github.tonyispht.devicealert.scan.GattResult
import io.github.tonyispht.devicealert.scan.NearbyDevice
import io.github.tonyispht.devicealert.scan.RingResult
import io.github.tonyispht.devicealert.scan.RingSession
import io.github.tonyispht.devicealert.ui.theme.Neon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Whether it is worth offering "Ring" for a device. Ringing uses the standard Immediate Alert service (0x1802), which a device
 * either has or has not; the only certain sign is the service being advertised, so for everything else this is a best guess:
 * connectable, and not a kind of device known to use its own app for that (Apple devices, Tile/AirTag-style trackers).
 * A device that answered "no Immediate Alert service" once is not offered again.
 */
object RingSupport {
    const val IMMEDIATE_ALERT_SHORT = "1802"

    fun advertisesRing(device: NearbyDevice): Boolean =
        device.serviceUuids.any { it.equals(IMMEDIATE_ALERT_SHORT, ignoreCase = true) || it.startsWith("00001802-", ignoreCase = true) }

    fun likely(device: NearbyDevice, identity: DeviceIdentity?, knownUnsupported: Boolean = false): Boolean {
        if (knownUnsupported || !device.connectable) return false
        if (advertisesRing(device)) return true
        if (device.manufacturerHex.containsKey(AppleGrouping.APPLE_COMPANY_ID)) return false
        if (identity != null && TrackerWatch.isTracker(identity)) return false
        return true
    }
}

/**
 * The three things you can do to a device from the list or its details: read details over a connection, locate it, and make it
 * ring. State lives here, not in a row, so a result started from the list is still there when the details open. One connection
 * for ringing at a time; starting a second ring stops the first.
 */
class DeviceActions(
    private val context: Context,
    private val scope: CoroutineScope,
    private val nearby: NearbyViewModel,
) {
    private val session = RingSession(context)

    private var readingNow by mutableStateOf<Set<String>>(emptySet())
    private val results = mutableStateMapOf<String, GattResult>()
    private val notes = mutableStateMapOf<String, String>()
    private val noRing = mutableStateMapOf<String, Boolean>()

    /**
     * The device whose read just finished with data. The list does not show read values itself: the device sheet opens
     * for this device (see NearbyDialogs), which clears it.
     */
    var readReady by mutableStateOf<NearbyDevice?>(null)

    /** Address of the device ringing now, if any. */
    var ringing by mutableStateOf<String?>(null)
        private set

    /** Address of the device a ring request is in flight for, if any. */
    var ringBusy by mutableStateOf<String?>(null)
        private set

    fun isReading(address: String): Boolean = address in readingNow
    fun result(address: String): GattResult? = results[address]

    /** One line about the latest read or ring on this device, for the list row and the details. */
    fun note(address: String): String? = notes[address]

    fun canRing(device: NearbyDevice, identity: DeviceIdentity?): Boolean =
        RingSupport.likely(device, identity, noRing[device.address] == true)

    private fun game(kind: io.github.tonyispht.devicealert.core.GameAction) {
        val repo = (context.applicationContext as? io.github.tonyispht.devicealert.DeviceAlertApp)?.container?.gameRepository ?: return
        scope.launch { repo.record(io.github.tonyispht.devicealert.core.GameEvent.Action(kind)) }
    }

    fun read(device: NearbyDevice) {
        val address = device.address
        if (address in readingNow) return
        readingNow = readingNow + address
        results.remove(address)
        notes[address] = "Connecting…"
        scope.launch {
            val result = runCatching { GattReader(context).read(address) }.getOrElse { GattResult.Failure(it.message ?: "Could not read the device") }
            results[address] = result
            when (result) {
                is GattResult.Success -> {
                    val name = result.items.firstOrNull { it.characteristic == "2a00" }?.value
                    val model = result.items.firstOrNull { it.characteristic == "2a24" }?.value
                    nearby.saveRead(address, name, model)
                    game(io.github.tonyispht.devicealert.core.GameAction.CONNECT)
                    notes.remove(address)
                    readReady = device
                }
                is GattResult.Failure -> notes[address] = result.reason
            }
            readingNow = readingNow - address
        }
    }

    fun toggleRing(device: NearbyDevice) {
        val address = device.address
        if (ringBusy != null) return
        scope.launch {
            ringBusy = address
            if (ringing == address) {
                session.stop()
                ringing = null
                notes.remove(address)
            } else {
                ringing?.let { previous ->
                    session.stop()
                    notes.remove(previous)
                    ringing = null
                }
                notes[address] = "Connecting…"
                when (val r = session.start(address)) {
                    is RingResult.Ringing -> { ringing = address; notes[address] = "Ringing. Tap again to stop."; game(io.github.tonyispht.devicealert.core.GameAction.RING) }
                    is RingResult.Unsupported -> { noRing[address] = true; notes[address] = r.reason }
                    is RingResult.Failed -> notes[address] = r.reason
                }
            }
            ringBusy = null
        }
    }

    /** Stops any ring, for example before the Locate screen opens its own connection. */
    fun stopRing() {
        val address = ringing ?: return
        ringing = null
        notes.remove(address)
        CoroutineScope(Dispatchers.Main).launch { session.stop() }
    }

    fun shutdown() {
        CoroutineScope(Dispatchers.Main).launch { session.stop() }
    }
}

@Composable
fun rememberDeviceActions(nearby: NearbyViewModel): DeviceActions {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val actions = remember(nearby) { DeviceActions(context, scope, nearby) }
    DisposableEffect(actions) { onDispose { actions.shutdown() } }
    return actions
}

enum class ActionIconKind { READ, LOCATE, RING }

private val ACTION_ICON_SIZE = 32.dp

/** The small row of icons on a device in the list: read details, locate, ring (when the device looks able to). */
@Composable
fun DeviceActionIcons(device: NearbyDevice, identity: DeviceIdentity, actions: DeviceActions, onLocate: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val reading = actions.isReading(device.address)
        ActionIcon(
            ActionIconKind.READ, "Read details", enabled = device.connectable && !reading, busy = reading, active = actions.result(device.address) is GattResult.Success,
            onClick = { actions.read(device) },
        )
        ActionIcon(ActionIconKind.LOCATE, "Locate", enabled = true, busy = false, active = false, onClick = onLocate)
        if (actions.canRing(device, identity)) {
            val ringing = actions.ringing == device.address
            ActionIcon(
                ActionIconKind.RING, if (ringing) "Stop ring" else "Ring", enabled = actions.ringBusy == null,
                busy = actions.ringBusy == device.address, active = ringing, onClick = { actions.toggleRing(device) },
            )
        } else {
            // Keep the space, so the signal numbers and icons line up down the list.
            androidx.compose.foundation.layout.Spacer(Modifier.size(ACTION_ICON_SIZE))
        }
    }
}

@Composable
private fun ActionIcon(kind: ActionIconKind, description: String, enabled: Boolean, busy: Boolean, active: Boolean, onClick: () -> Unit) {
    val tint = if (active) Neon.Green else Neon.Cyan
    Box(
        Modifier
            .size(ACTION_ICON_SIZE)
            .clip(CircleShape)
            .semantics { contentDescription = description }
            .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .alpha(if (enabled || busy) 1f else 0.35f),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = tint)
        } else {
            Canvas(Modifier.size(18.dp)) { drawActionIcon(kind, tint, active) }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawActionIcon(kind: ActionIconKind, color: Color, filled: Boolean) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
    when (kind) {
        ActionIconKind.READ -> {
            drawCircle(color, radius = w / 2f - 1.dp.toPx(), style = stroke)
            drawCircle(color, radius = 1.2.dp.toPx(), center = Offset(w / 2f, h * 0.30f))
            drawLine(color, Offset(w / 2f, h * 0.45f), Offset(w / 2f, h * 0.76f), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
        }
        ActionIconKind.LOCATE -> {
            val c = Offset(w / 2f, h / 2f)
            drawCircle(color, radius = w * 0.30f, center = c, style = stroke)
            drawCircle(color, radius = 1.4.dp.toPx(), center = c)
            val t = 1.8.dp.toPx()
            drawLine(color, Offset(c.x, 0f), Offset(c.x, h * 0.22f), strokeWidth = t, cap = StrokeCap.Round)
            drawLine(color, Offset(c.x, h), Offset(c.x, h * 0.78f), strokeWidth = t, cap = StrokeCap.Round)
            drawLine(color, Offset(0f, c.y), Offset(w * 0.22f, c.y), strokeWidth = t, cap = StrokeCap.Round)
            drawLine(color, Offset(w, c.y), Offset(w * 0.78f, c.y), strokeWidth = t, cap = StrokeCap.Round)
        }
        ActionIconKind.RING -> {
            val bell = Path().apply {
                moveTo(w * 0.18f, h * 0.72f)
                cubicTo(w * 0.28f, h * 0.64f, w * 0.30f, h * 0.52f, w * 0.30f, h * 0.40f)
                cubicTo(w * 0.30f, h * 0.24f, w * 0.38f, h * 0.16f, w * 0.50f, h * 0.16f)
                cubicTo(w * 0.62f, h * 0.16f, w * 0.70f, h * 0.24f, w * 0.70f, h * 0.40f)
                cubicTo(w * 0.70f, h * 0.52f, w * 0.72f, h * 0.64f, w * 0.82f, h * 0.72f)
                close()
            }
            drawPath(bell, color, style = if (filled) Fill else stroke)
            drawCircle(color, radius = 1.6.dp.toPx(), center = Offset(w / 2f, h * 0.88f))
        }
    }
}
