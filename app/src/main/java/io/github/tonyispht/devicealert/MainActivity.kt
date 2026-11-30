package io.github.tonyispht.devicealert

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.tonyispht.devicealert.ui.HomeScreen
import io.github.tonyispht.devicealert.ui.theme.DeviceAlertTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DeviceAlertTheme {
                HomeScreen()
            }
        }
    }
}
