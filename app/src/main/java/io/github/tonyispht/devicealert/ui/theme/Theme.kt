package io.github.tonyispht.devicealert.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/** Neon hacker palette: near-black surfaces with green, cyan and magenta accents. Contrast kept high for readability. */
object Neon {
    val Black = Color(0xFF05070A)
    val Panel = Color(0xFF0B131B)
    val PanelHigh = Color(0xFF111D28)
    val Green = Color(0xFF39FF14)
    val Cyan = Color(0xFF00E5FF)
    val Magenta = Color(0xFFFF2BD6)
    val Red = Color(0xFFFF4D6D)
    val Text = Color(0xFFD6FFE8)
    val TextDim = Color(0xFF8FB8A3)
    val Line = Color(0xFF1E7A4F)
}

private val NeonColors = darkColorScheme(
    primary = Neon.Green,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF0B3D1F),
    onPrimaryContainer = Neon.Green,
    secondary = Neon.Cyan,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF053A44),
    onSecondaryContainer = Neon.Cyan,
    tertiary = Neon.Magenta,
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF4A0F3F),
    onTertiaryContainer = Neon.Magenta,
    background = Neon.Black,
    onBackground = Neon.Text,
    surface = Neon.Black,
    onSurface = Neon.Text,
    surfaceVariant = Neon.PanelHigh,
    onSurfaceVariant = Neon.TextDim,
    surfaceContainerLowest = Neon.Black,
    surfaceContainerLow = Neon.Panel,
    surfaceContainer = Neon.Panel,
    surfaceContainerHigh = Neon.PanelHigh,
    surfaceContainerHighest = Neon.PanelHigh,
    outline = Neon.Line,
    outlineVariant = Color(0xFF14402D),
    error = Neon.Red,
    onError = Color.Black,
    errorContainer = Color(0xFF4A1020),
    onErrorContainer = Neon.Red,
)

private val NeonShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(3.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(6.dp),
    extraLarge = RoundedCornerShape(8.dp),
)

private fun Typography.monospaced(): Typography {
    // Slightly smaller text overall so more fits on screen.
    fun TextStyle.mono() = copy(
        fontFamily = FontFamily.Monospace,
        fontSize = fontSize * 0.9f,
        lineHeight = lineHeight * 0.9f,
    )
    return copy(
        displayLarge = displayLarge.mono(), displayMedium = displayMedium.mono(), displaySmall = displaySmall.mono(),
        headlineLarge = headlineLarge.mono(), headlineMedium = headlineMedium.mono(), headlineSmall = headlineSmall.mono(),
        titleLarge = titleLarge.mono(), titleMedium = titleMedium.mono(), titleSmall = titleSmall.mono(),
        bodyLarge = bodyLarge.mono(), bodyMedium = bodyMedium.mono(), bodySmall = bodySmall.mono(),
        labelLarge = labelLarge.mono(), labelMedium = labelMedium.mono(), labelSmall = labelSmall.mono(),
    )
}

/** Always the neon dark theme, whatever the system setting is. */
@Composable
fun DeviceAlertTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NeonColors,
        shapes = NeonShapes,
        typography = Typography().monospaced(),
        content = content,
    )
}
