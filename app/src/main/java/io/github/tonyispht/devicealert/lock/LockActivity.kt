package io.github.tonyispht.devicealert.lock

import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Bundle
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.core.safety.PinLock
import io.github.tonyispht.devicealert.ui.theme.DeviceAlertTheme
import io.github.tonyispht.devicealert.ui.theme.Neon

/** Sits on top of the app until the PIN or a fingerprint is given. Back leaves the app. */
class LockActivity : ComponentActivity() {
    private var cancel: CancellationSignal? = null
    private val lock get() = (application as DeviceAlertApp).container.appLock

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            DeviceAlertTheme {
                BackHandler { moveTaskToBack(true) }
                var pin by remember { mutableStateOf("") }
                var error by remember { mutableStateOf<String?>(null) }
                fun submit() {
                    if (lock.check(pin)) {
                        open()
                    } else {
                        pin = ""
                        val wait = lock.waitLeft()
                        error = if (wait > 0) "Too many wrong tries. Wait ${(wait + 999) / 1000} s." else "Wrong PIN."
                    }
                }
                Surface(Modifier.fillMaxSize(), color = Neon.Panel) {
                    Column(
                        Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("LOCKED", style = MaterialTheme.typography.headlineSmall, color = Neon.Green)
                        OutlinedTextField(
                            value = pin,
                            onValueChange = { v -> pin = v.filter { it.isDigit() }.take(PinLock.MAX_DIGITS) },
                            label = { Text("PIN") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                        )
                        Button(onClick = { submit() }, enabled = pin.length >= PinLock.MIN_DIGITS) { Text("UNLOCK") }
                        if (lock.biometric) TextButton(onClick = { askBiometric() }) { Text("Use fingerprint or face") }
                        error?.let { Text(it, color = Neon.Magenta) }
                    }
                }
            }
        }
        if (savedInstanceState == null && lock.biometric) window.decorView.post { askBiometric() }
    }

    private fun open() {
        lock.unlock()
        finish()
    }

    private fun askBiometric() {
        cancel?.cancel()
        val signal = CancellationSignal().also { cancel = it }
        runCatching {
            BiometricPrompt.Builder(this)
                .setTitle("Unlock DeviceAlert")
                .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK)
                .setNegativeButton("Use PIN", mainExecutor) { _, _ -> }
                .build()
                .authenticate(
                    signal, mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = open()
                    },
                )
        }
    }

    override fun onStop() {
        cancel?.cancel()
        super.onStop()
    }
}
