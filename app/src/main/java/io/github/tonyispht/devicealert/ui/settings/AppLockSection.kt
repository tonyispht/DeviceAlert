package io.github.tonyispht.devicealert.ui.settings

import android.app.Activity
import android.hardware.biometrics.BiometricManager
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.core.safety.PinLock
import io.github.tonyispht.devicealert.ui.theme.Neon

private enum class LockDialog { SET, CHANGE, OFF }

/** Turns the PIN lock on, changes it or turns it off. */
@Composable
fun AppLockSection() {
    val context = LocalContext.current
    val lock = remember { (context.applicationContext as DeviceAlertApp).container.appLock }
    var enabled by remember { mutableStateOf(lock.enabled) }
    var biometric by remember { mutableStateOf(lock.biometric) }
    var dialog by remember { mutableStateOf<LockDialog?>(null) }
    val canBiometric = remember {
        context.getSystemService(BiometricManager::class.java)
            ?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
    }
    fun secure(on: Boolean) {
        val window = (context as? Activity)?.window ?: return
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("App lock", style = MaterialTheme.typography.titleMedium)
        Text(
            "Asks for a PIN to open the app and hides it from screenshots and the recent-apps view. Notifications and the " +
                "quick settings tile still work without it. There is no way to recover a forgotten PIN except clearing the " +
                "app's data, so keep a backup.",
            style = MaterialTheme.typography.bodySmall, color = Neon.TextDim,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!enabled) OutlinedButton(onClick = { dialog = LockDialog.SET }) { Text("Set a PIN") }
            else {
                OutlinedButton(onClick = { dialog = LockDialog.CHANGE }) { Text("Change PIN") }
                OutlinedButton(onClick = { dialog = LockDialog.OFF }) { Text("Turn off") }
            }
        }
        if (enabled && canBiometric) {
            FilterChip(selected = biometric, onClick = { biometric = !biometric; lock.biometric = biometric }, label = { Text("Fingerprint or face") })
        }
    }

    val mode = dialog ?: return
    var current by remember(mode) { mutableStateOf("") }
    var first by remember(mode) { mutableStateOf("") }
    var second by remember(mode) { mutableStateOf("") }
    var error by remember(mode) { mutableStateOf<String?>(null) }

    @Composable
    fun PinField(value: String, label: String, onChange: (String) -> Unit) = OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() }.take(PinLock.MAX_DIGITS)) },
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
    )

    AlertDialog(
        onDismissRequest = { dialog = null },
        title = { Text(if (mode == LockDialog.OFF) "Turn off the lock" else "Set a PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode != LockDialog.SET) PinField(current, "Current PIN") { current = it }
                if (mode != LockDialog.OFF) {
                    PinField(first, "New PIN (${PinLock.MIN_DIGITS} or more digits)") { first = it }
                    PinField(second, "New PIN again") { second = it }
                }
                error?.let { Text(it, color = Neon.Magenta) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                error = when {
                    mode != LockDialog.OFF && !PinLock.valid(first) -> "Use ${PinLock.MIN_DIGITS} to ${PinLock.MAX_DIGITS} digits."
                    mode != LockDialog.OFF && first != second -> "The two new PINs differ."
                    mode != LockDialog.SET && !lock.check(current) ->
                        if (lock.waitLeft() > 0) "Too many wrong tries. Wait ${(lock.waitLeft() + 999) / 1000} s." else "Current PIN is wrong."
                    else -> null
                }
                if (error != null) return@TextButton
                if (mode == LockDialog.OFF) {
                    lock.disable()
                    biometric = false
                } else {
                    lock.setPin(first)
                    lock.biometric = biometric
                }
                enabled = lock.enabled
                secure(enabled)
                dialog = null
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
    )
}
