package io.github.tonyispht.devicealert.ui.safety

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.tonyispht.devicealert.core.safety.NfcTagInfo
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.theme.Neon

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** The web link stored on a tag, or null when it has none that can be read. */
private fun readLink(tag: Tag): String? {
    val ndef = Ndef.get(tag) ?: return null
    val message = ndef.cachedNdefMessage ?: runCatching {
        ndef.use {
            it.connect()
            it.ndefMessage
        }
    }.getOrNull() ?: return null
    return message.records.firstNotNullOfOrNull { it.toUri()?.toString() }
}

/** Hold the phone against a found tag to read the link its maker stored on it. */
@Composable
fun NfcScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val adapter = remember { NfcAdapter.getDefaultAdapter(context) }
    var info by remember { mutableStateOf<NfcTagInfo?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var on by remember { mutableStateOf(adapter?.isEnabled == true) }

    LifecycleResumeEffect(adapter) {
        on = adapter?.isEnabled == true
        val activity = context.activity()
        if (adapter != null && activity != null && on) {
            val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V
            adapter.enableReaderMode(
                activity,
                { tag ->
                    val link = readLink(tag)
                    activity.runOnUiThread {
                        info = link?.let { NfcTagInfo.of(it) }
                        note = if (link == null) "A tag was touched, but no link could be read from it. Hold it still and try again." else null
                    }
                },
                flags, null,
            )
        }
        onPauseOrDispose { if (adapter != null && activity != null) runCatching { adapter.disableReaderMode(activity) } }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedButton(onClick = onClose) { Text("BACK") }
        Text("READ A FOUND TAG", style = MaterialTheme.typography.titleLarge, color = Neon.Green)
        Text(
            when {
                adapter == null -> "This phone has no NFC."
                !on -> "NFC is off. Turn it on in the phone's settings, then come back."
                else -> "Hold the back of the phone against the tag. An AirTag is read on its white side."
            },
        )
        note?.let { Text(it, color = Neon.Magenta) }
        info?.let { tag ->
            NeonPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tag.maker ?: "Not a known tracker maker's link", style = MaterialTheme.typography.titleMedium, color = if (tag.maker != null) Neon.Cyan else Neon.Magenta)
                    SelectionContainer { Text(tag.url, style = MaterialTheme.typography.bodySmall) }
                    if (tag.canOpen) {
                        Button(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(tag.url))) } }) { Text("OPEN LINK") }
                    }
                    Text(
                        "Opening the link contacts that website. A maker's page usually shows the serial number: screenshot it and keep it for the police.",
                        style = MaterialTheme.typography.bodySmall, color = Neon.TextDim,
                    )
                }
            }
        }
    }
}
