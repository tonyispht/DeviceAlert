package io.github.tonyispht.devicealert.ui.common

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.ui.theme.Neon

/** A tiny "?" that opens a short explanation, so screens can stay free of paragraphs. */
@Composable
fun InfoTip(text: String, modifier: Modifier = Modifier, title: String? = null) {
    var open by remember { mutableStateOf(false) }
    Box(
        modifier.size(28.dp).clickable(role = Role.Button, onClickLabel = title ?: text.take(40)) { open = true },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(15.dp).border(1.dp, Neon.Cyan.copy(alpha = 0.75f), CircleShape), contentAlignment = Alignment.Center) {
            Text("?", fontSize = 10.sp, lineHeight = 10.sp, color = Neon.Cyan, fontWeight = FontWeight.Bold)
        }
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = title?.let { { Text(it) } },
            text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.action_ok)) } },
        )
    }
}

/** A heading with its explanation behind a "?". */
@Composable
fun TitleWithTip(title: String, tip: String?, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (tip != null) InfoTip(tip, title = title)
    }
}
