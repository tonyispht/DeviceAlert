package io.github.tonyispht.devicealert.ui.common

import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tonyispht.devicealert.core.DeviceCategory

/** Small symbol for each device category, shown at the start of a list row. */
object CategoryIcons {
    const val CAR = "🚗"
    const val UNKNOWN = "📶"

    fun of(category: DeviceCategory?): String = when (category) {
        DeviceCategory.TRACKERS -> "📍"
        DeviceCategory.AUDIO -> "🎧"
        DeviceCategory.WEARABLES -> "⌚"
        DeviceCategory.PHONES_COMPUTERS -> "📱"
        DeviceCategory.CAMERAS -> "📷"
        DeviceCategory.GAMING -> "🎮"
        DeviceCategory.SMART_HOME -> "💡"
        DeviceCategory.VEHICLES -> CAR
        DeviceCategory.SENSORS -> "🌡"
        DeviceCategory.SECURITY -> "🛡"
        DeviceCategory.NETWORK -> "🛜"
        DeviceCategory.OTHER, null -> UNKNOWN
    }
}

/** A tiny icon: [symbol] at a fixed width so the rows line up. [label] is read out by screen readers. */
@Composable
fun TinyIcon(symbol: String, label: String, modifier: Modifier = Modifier, small: Boolean = false) {
    Text(
        symbol,
        fontSize = if (small) 10.sp else 13.sp,
        textAlign = TextAlign.Center,
        modifier = modifier.width(if (small) 14.dp else 18.dp).semantics { contentDescription = label },
    )
}

@Composable
fun CategoryIcon(category: DeviceCategory?, modifier: Modifier = Modifier) =
    TinyIcon(CategoryIcons.of(category), category?.label ?: "Unknown device", modifier)
