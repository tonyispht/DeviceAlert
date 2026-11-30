package io.github.tonyispht.devicealert.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.ui.theme.DeviceAlertTheme

/**
 * Placeholder home screen. It shows the fixed "Stopped" state only; the Start button is disabled
 * because no monitoring exists yet. The watch list is reachable from here.
 */
@Composable
fun HomeScreen(onOpenWatchList: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.home_title),
                style = MaterialTheme.typography.headlineLarge,
            )
            Text(
                text = stringResource(R.string.home_tagline),
                style = MaterialTheme.typography.bodyLarge,
            )

            Card(modifier = Modifier.padding(top = 8.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.home_status_label),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        text = stringResource(R.string.home_status_stopped),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            }

            val unavailable = stringResource(R.string.home_start_unavailable_description)
            Button(
                onClick = {},
                enabled = false,
                modifier = Modifier.semantics { contentDescription = unavailable },
            ) {
                Text(stringResource(R.string.home_start))
            }

            OutlinedButton(onClick = onOpenWatchList) {
                Text(stringResource(R.string.home_open_watchlist))
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.home_phase_note),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.home_limits_note),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    DeviceAlertTheme { HomeScreen(onOpenWatchList = {}) }
}
