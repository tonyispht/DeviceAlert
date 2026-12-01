package io.github.tonyispht.devicealert.ui.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tonyispht.devicealert.core.NearbyOrder
import io.github.tonyispht.devicealert.ui.theme.Neon

/** True while the monitoring service is running; screens show a small pulsing LIVE marker. */
val LocalMonitoringActive = compositionLocalOf { false }

/** Dark backdrop with a faint grid and a slow scan line. */
@Composable
fun NeonBackdrop(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val transition = rememberInfiniteTransition(label = "backdrop")
    val scan by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(7000, easing = LinearEasing), RepeatMode.Restart), label = "scan")
    Box(
        modifier
            .fillMaxSize()
            .background(Neon.Black)
            .drawBehind {
                val step = 28.dp.toPx()
                var x = 0f
                while (x < size.width) { drawLine(Neon.Green.copy(alpha = 0.045f), Offset(x, 0f), Offset(x, size.height)); x += step }
                var y = 0f
                while (y < size.height) { drawLine(Neon.Green.copy(alpha = 0.045f), Offset(0f, y), Offset(size.width, y)); y += step }
                val sy = size.height * scan
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, Neon.Cyan.copy(alpha = 0.09f), Color.Transparent), startY = sy - 60.dp.toPx(), endY = sy + 60.dp.toPx()),
                    topLeft = Offset(0f, sy - 60.dp.toPx()),
                    size = Size(size.width, 120.dp.toPx()),
                )
            },
    ) {
        // Default text colour for everything drawn on the backdrop; panels and transparent Scaffolds inherit it.
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Neon.Text) { content() }
    }
}

/** Bordered panel with corner brackets. Content is laid out without padding; add your own. */
@Composable
fun NeonPanel(modifier: Modifier = Modifier, accent: Color = Neon.Line, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(4.dp)
    Column(
        modifier
            .background(Neon.Panel.copy(alpha = 0.9f), shape)
            .border(1.dp, accent.copy(alpha = 0.55f), shape)
            .drawBehind {
                val l = 10.dp.toPx(); val w = 2.dp.toPx(); val c = accent
                drawLine(c, Offset(0f, 0f), Offset(l, 0f), w); drawLine(c, Offset(0f, 0f), Offset(0f, l), w)
                drawLine(c, Offset(size.width, size.height), Offset(size.width - l, size.height), w)
                drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - l), w)
            },
    ) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Neon.Text) { content() }
    }
}

/** Compact top bar: "> TITLE", LIVE marker, and an animated line underneath. Same slots as a Material TopAppBar. */
@Composable
fun NeonTopBar(
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val transition = rememberInfiniteTransition(label = "topbar")
    val sweep by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "sweep")
    Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            navigationIcon()
            ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(color = Neon.Green, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text("> ")
                    title()
                }
            }
            LiveBadge()
            actions()
        }
        Canvas(Modifier.fillMaxWidth().height(2.dp)) {
            drawRect(Neon.Line.copy(alpha = 0.5f))
            val w = size.width
            val x = (w + 120.dp.toPx()) * sweep - 120.dp.toPx()
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, Neon.Green, Color.Transparent), startX = x, endX = x + 120.dp.toPx()),
            )
        }
    }
}

@Composable
fun LiveBadge() {
    if (!LocalMonitoringActive.current) return
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 8.dp)) {
        PulseDot(Neon.Green, 8.dp)
        Text(" LIVE", style = MaterialTheme.typography.labelSmall, color = Neon.Green)
    }
}

@Composable
fun PulseDot(color: Color, size: Dp) {
    val transition = rememberInfiniteTransition(label = "dot")
    val a by transition.animateFloat(0.35f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "a")
    Box(Modifier.size(size).alpha(a).background(color, RoundedCornerShape(50)))
}

/** "// LABEL" caption above a group. */
@Composable
fun SectionLabel(text: String, trailing: String? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("// " + text.uppercase(), style = MaterialTheme.typography.labelMedium, color = Neon.Cyan, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelMedium, color = Neon.TextDim)
    }
}

/** Radar: ripples and a rotating sweep while [active], a dim static dial when not. */
@Composable
fun RadarPulse(active: Boolean, size: Dp = 84.dp) {
    val transition = rememberInfiniteTransition(label = "radar")
    val sweep by transition.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "sweep")
    val ripple by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "ripple")
    val color = if (active) Neon.Green else Neon.Line
    Canvas(Modifier.size(size)) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val r = this.size.minDimension / 2f - 2.dp.toPx()
        for (f in listOf(1f, 0.66f, 0.33f)) drawCircle(color.copy(alpha = 0.45f), r * f, c, style = Stroke(1.dp.toPx()))
        drawLine(color.copy(alpha = 0.3f), Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.dp.toPx())
        drawLine(color.copy(alpha = 0.3f), Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1.dp.toPx())
        if (active) {
            drawCircle(Neon.Green.copy(alpha = (1f - ripple) * 0.6f), r * ripple, c, style = Stroke(2.dp.toPx()))
            rotate(sweep, c) {
                drawArc(
                    Brush.sweepGradient(listOf(Color.Transparent, Neon.Green.copy(alpha = 0.55f)), c),
                    startAngle = -70f, sweepAngle = 70f, useCenter = true,
                    topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2),
                )
                drawLine(Neon.Green, c, Offset(c.x + r, c.y), 2.dp.toPx())
            }
        }
        drawCircle(if (active) Neon.Green else Neon.Red.copy(alpha = 0.8f), 4.dp.toPx(), c)
    }
}

/** Four small bars for signal strength. */
@Composable
fun SignalBars(rssi: Int, modifier: Modifier = Modifier) {
    val level = NearbyOrder.signalLevel(rssi)
    Canvas(modifier.size(width = 22.dp, height = 14.dp)) {
        val bw = 4.dp.toPx(); val gap = 1.dp.toPx()
        for (i in 0 until 4) {
            val h = size.height * (i + 1) / 4f
            drawRoundRect(
                if (i < level) Neon.Green else Neon.Line.copy(alpha = 0.4f),
                topLeft = Offset(i * (bw + gap), size.height - h),
                size = Size(bw, h),
                cornerRadius = CornerRadius(1.dp.toPx()),
            )
        }
    }
}

/** Cold cyan through green and yellow to hot magenta and red, for signal strength from 0 to 1. */
fun heatColor(strength: Float): Color {
    val stops = listOf(Neon.Cyan, Neon.Green, Color(0xFFFFE600), Neon.Magenta, Color(0xFFFF2A2A))
    val x = strength.coerceIn(0f, 1f) * (stops.size - 1)
    val i = x.toInt().coerceAtMost(stops.size - 2)
    return androidx.compose.ui.graphics.lerp(stops[i], stops[i + 1], x - i)
}
