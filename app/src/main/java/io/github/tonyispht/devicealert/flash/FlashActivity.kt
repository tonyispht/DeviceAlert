package io.github.tonyispht.devicealert.flash

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.ui.theme.DeviceAlertTheme
import kotlinx.coroutines.delay

/**
 * Full-screen neon red border that pulses and sweeps when an alert fires. It wakes the screen and shows over the
 * lock screen, then closes itself so the phone can go back to sleep. A tap closes it early. It shows only the
 * watch list label, never the address, because it can be visible on a locked phone.
 */
class FlashActivity : ComponentActivity() {
    private var label by mutableStateOf("")
    private var seconds by mutableIntStateOf(FlashSpec.MIN_SECONDS)
    private var generation by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        read(intent)
        setContent {
            DeviceAlertTheme {
                // A new alert while this is showing restarts the timer.
                LaunchedEffect(generation) {
                    delay(seconds * 1000L)
                    finish()
                }
                FlashContent(label = label, onDismiss = { finish() })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        read(intent)
    }

    private fun read(intent: Intent?) {
        label = intent?.getStringExtra(FlashLauncher.EXTRA_LABEL).orEmpty()
        seconds = (intent?.getIntExtra(FlashLauncher.EXTRA_SECONDS, FlashSpec.MIN_SECONDS) ?: FlashSpec.MIN_SECONDS)
            .coerceIn(FlashSpec.MIN_SECONDS, FlashSpec.MAX_SECONDS)
        generation++
    }
}

private val NeonRed = Color(0xFFFF0A2A)
private val HotWhite = Color(0xFFFFD6DC)

@Composable
private fun FlashContent(label: String, onDismiss: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "flash")
    val pulse by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF14000A))
            .clickable(onClick = onDismiss),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Canvas(Modifier.fillMaxSize().alpha(1f)) {
            val w = size.width
            val h = size.height
            // Glow: wide soft strokes that breathe, from the outside in.
            val layers = listOf(64.dp.toPx() to 0.10f, 40.dp.toPx() to 0.18f, 22.dp.toPx() to 0.32f, 8.dp.toPx() to 0.85f)
            for ((width, a) in layers) {
                val inset = width / 2f
                drawRect(
                    color = NeonRed.copy(alpha = (a * pulse).coerceIn(0f, 1f)),
                    topLeft = Offset(inset, inset),
                    size = Size(w - width, h - width),
                    style = Stroke(width = width),
                )
            }
            // A bright streak that runs around the border.
            val steps = 28
            val colors = List(steps + 1) { i ->
                val d = ((i % steps).toFloat() / steps - sweep + 1f) % 1f
                if (d < 0.22f) HotWhite.copy(alpha = 1f - d / 0.22f) else Color.Transparent
            }
            val stroke = 10.dp.toPx()
            drawRect(
                brush = Brush.sweepGradient(colors, Offset(w / 2f, h / 2f)),
                topLeft = Offset(stroke / 2f, stroke / 2f),
                size = Size(w - stroke, h - stroke),
                style = Stroke(width = stroke),
            )
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = androidx.compose.ui.res.stringResource(R.string.flash_title),
            color = NeonRed,
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.alpha(0.55f + 0.45f * pulse),
        )
        if (label.isNotBlank()) {
            Text(
                text = label,
                color = HotWhite,
                fontSize = 26.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        Text(
            text = androidx.compose.ui.res.stringResource(R.string.flash_dismiss),
            color = Color(0xFFB36070),
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 40.dp),
        )
    }
}
