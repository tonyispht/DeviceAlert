package io.github.tonyispht.devicealert.ui.collection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.CollectionRecord
import io.github.tonyispht.devicealert.core.CollectionView
import io.github.tonyispht.devicealert.core.DeviceCategory
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.common.NeonTopBar
import io.github.tonyispht.devicealert.ui.common.SectionLabel
import io.github.tonyispht.devicealert.ui.theme.Neon
import java.text.DateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date

private fun formatTime(millis: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(millis))

/** One device of the collection: what is known about it, your name and notes, and the days it was seen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionDetailScreen(viewModel: CollectionDetailViewModel, onBack: () -> Unit, onShowMap: () -> Unit = {}) {
    val record by viewModel.record.collectAsStateWithLifecycle()
    val days by viewModel.days.collectAsStateWithLifecycle()
    val names by viewModel.names.collectAsStateWithLifecycle()
    val r = record
    val custom = r?.let { names.find(it.address, it.name)?.name }
    var notes by rememberSaveable(viewModel.address) { mutableStateOf("") }
    var name by rememberSaveable(viewModel.address) { mutableStateOf("") }
    var filled by rememberSaveable(viewModel.address) { mutableStateOf(false) }
    LaunchedEffect(r != null) {
        if (r != null && !filled) {
            notes = r.notes.orEmpty()
            name = custom.orEmpty()
            filled = true
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            NeonTopBar(
                title = { Text(stringResource(R.string.collection_detail_title)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(12.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (r == null) {
                Text(stringResource(R.string.collection_detail_missing), color = Neon.TextDim)
                return@Column
            }
            Text(
                CollectionView.displayName(r, custom).ifBlank { stringResource(R.string.collection_unnamed) },
                style = MaterialTheme.typography.titleLarge,
            )
            if (r.isGroup) Text(stringResource(R.string.collection_detail_group_note), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)

            val unknown = stringResource(R.string.collection_detail_unknown)
            val category = DeviceCategory.entries.firstOrNull { it.name == r.category }?.label
            NeonPanel(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (!r.isGroup) {
                        Fact(R.string.collection_fact_address, r.address)
                        Fact(R.string.collection_fact_address_kind, stringResource(kindLabel(r.addressKind)))
                    }
                    Fact(R.string.collection_fact_category, category ?: unknown)
                    Fact(R.string.collection_fact_type, r.type ?: unknown)
                    Fact(R.string.collection_fact_vendor, r.vendor ?: unknown)
                    if (!r.isGroup) {
                        Fact(R.string.collection_fact_model, r.model ?: unknown)
                        Fact(R.string.collection_fact_adv_name, r.name ?: unknown)
                        Fact(R.string.collection_fact_read_name, r.readName ?: unknown)
                    }
                    Fact(R.string.collection_fact_first, formatTime(r.firstSeenMillis))
                    Fact(R.string.collection_fact_last, formatTime(r.lastSeenMillis))
                    Fact(R.string.collection_fact_days, "${r.daysSeen}")
                    Fact(R.string.collection_fact_sightings, "${r.sightings}")
                    Fact(R.string.collection_fact_visits, "${r.visits}")
                    Fact(R.string.collection_fact_strongest, "${r.maxRssi} dBm")
                    if (r.isGroup) Fact(R.string.collection_fact_peak, "${r.peakAtOnce}")
                }
            }

            val favLabel = stringResource(R.string.collection_detail_favorite)
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { role = Role.Switch },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(favLabel, modifier = Modifier.weight(1f))
                Switch(checked = r.favorite, onCheckedChange = viewModel::setFavorite)
            }

            if (!r.isGroup) {
                SectionLabel(stringResource(R.string.collection_detail_your_name))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                OutlinedButton(onClick = { viewModel.saveName(name) }) { Text(stringResource(R.string.collection_detail_save_name)) }
                OutlinedButton(onClick = onShowMap) { Text("Show on map") }
            }

            SectionLabel(stringResource(R.string.collection_detail_notes))
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it.take(CollectionDetailViewModel.MAX_NOTES) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 6,
            )
            OutlinedButton(onClick = { viewModel.saveNotes(notes) }) { Text(stringResource(R.string.collection_detail_save_notes)) }

            SectionLabel(stringResource(R.string.collection_detail_history), "${days.size}")
            if (days.isEmpty()) Text(stringResource(R.string.collection_detail_history_empty), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
            val fmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            days.take(HISTORY_DAYS).forEach { d ->
                Text(
                    stringResource(R.string.collection_detail_day_row, LocalDate.ofEpochDay(d.day).format(fmt), d.sightings, d.maxRssi),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (days.size > HISTORY_DAYS) Text(stringResource(R.string.collection_detail_history_more, days.size - HISTORY_DAYS), style = MaterialTheme.typography.labelSmall, color = Neon.TextDim)
            Text(stringResource(R.string.collection_privacy), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
        }
    }
}

private const val HISTORY_DAYS = 60

private fun kindLabel(kind: String): Int = when (kind) {
    "PUBLIC" -> R.string.collection_kind_public
    "RANDOM" -> R.string.collection_kind_random
    else -> R.string.collection_detail_unknown
}

@Composable
private fun Fact(label: Int, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(stringResource(label), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim, modifier = Modifier.weight(0.42f))
        Text(value, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.58f))
    }
}
