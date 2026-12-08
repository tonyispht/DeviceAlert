package io.github.tonyispht.devicealert

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import io.github.tonyispht.devicealert.alert.AlertNotifications
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
        if (savedInstanceState == null) {
            val app = application as DeviceAlertApp
            lifecycleScope.launch {
                val enabled = runCatching { app.container.settingsRepository.settings.first().soundEnabled }.getOrDefault(true)
                io.github.tonyispht.devicealert.alert.IntroSound.playOnce(applicationContext, enabled)
            }
        }
        // "Keep screen always on": the window flag only holds while this screen is showing.
        val keepOnSettings = (application as DeviceAlertApp).container.settingsRepository.settings
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                keepOnSettings.map { it.keepScreenOn }.distinctUntilChanged().collect { on ->
                    if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }
        setContent {
            DeviceAlertTheme {
                AppRoot()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val lock = (application as DeviceAlertApp).container.appLock
        // With a lock set, the app's contents are also kept out of screenshots and the recent-apps preview.
        if (lock.enabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (lock.needsUnlock()) startActivity(Intent(this, io.github.tonyispht.devicealert.lock.LockActivity::class.java))
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) (application as DeviceAlertApp).container.appLock.leave()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    companion object {
        const val ACTION_LOCATE = "io.github.tonyispht.devicealert.action.LOCATE"
        const val EXTRA_LOCATE = "io.github.tonyispht.devicealert.extra.LOCATE"
    }

    /** A tap on an alert notification carries the stored detection id. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.action == ACTION_LOCATE) {
            val container = (application as DeviceAlertApp).container
            val address = intent.getStringExtra(EXTRA_LOCATE) ?: return
            container.alertCoordinator.dismiss(address)
            container.locateRequests.value = address
            return
        }
        val id = intent?.getLongExtra(AlertNotifications.EXTRA_DETECTION_ID, 0L) ?: 0L
        if (id > 0L) {
            (application as DeviceAlertApp).container.openDetectionRequests.value = id
        }
    }
}
