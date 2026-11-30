package io.github.tonyispht.devicealert

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import io.github.tonyispht.devicealert.alert.AlertNotifications
import io.github.tonyispht.devicealert.ui.AppRoot
import io.github.tonyispht.devicealert.ui.theme.DeviceAlertTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            DeviceAlertTheme {
                AppRoot()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** A tap on an alert notification carries the stored detection id. */
    private fun handleIntent(intent: Intent?) {
        val id = intent?.getLongExtra(AlertNotifications.EXTRA_DETECTION_ID, 0L) ?: 0L
        if (id > 0L) {
            (application as DeviceAlertApp).container.openDetectionRequests.value = id
        }
    }
}
