package io.github.tonyispht.devicealert.ui.collection

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.R
import kotlinx.coroutines.launch
import io.github.tonyispht.devicealert.core.CollectionRecord
import io.github.tonyispht.devicealert.core.CollectionSort
import io.github.tonyispht.devicealert.core.DeviceCategory
import io.github.tonyispht.devicealert.core.MatchType
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.common.NeonTopBar
import io.github.tonyispht.devicealert.ui.common.SectionLabel
import io.github.tonyispht.devicealert.ui.nearby.LocateScreen
import io.github.tonyispht.devicealert.ui.nearby.NearbyDialogs
import io.github.tonyispht.devicealert.ui.nearby.NearbyViewModel
import io.github.tonyispht.devicealert.ui.nearby.ago
import io.github.tonyispht.devicealert.ui.nearby.rememberNearbyUiState
import io.github.tonyispht.devicealert.ui.theme.Neon
import kotlinx.coroutines.delay

private fun sortLabel(s: CollectionSort): Int = when (s) {
    CollectionSort.NEWEST -> R.string.collection_sort_newest
    CollectionSort.LAST_SEEN -> R.string.collection_sort_last_seen
    CollectionSort.MOST_SEEN -> R.string.collection_sort_most_seen
    CollectionSort.STRONGEST -> R.string.collection_sort_strongest
    CollectionSort.NAME -> R.string.collection_sort_name
}

/**
 * Every device the app has recognised, kept on the phone. Tapping a device that is nearby opens the usual device
 * sheet; any other device opens its detail page. A long press always opens the detail page.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CollectionScreen(
    viewModel: CollectionViewModel,
    nearby: NearbyViewModel,
    onBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onPickDevice: (MatchType, String, String) -> Unit,
) {
    val listing by viewModel.listing.collectAsStateWithLifecycle()
    val options by viewModel.options.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val entries by nearby.entries.collectAsStateWithLifecycle()
    val ui = rememberNearbyUiState()
    val now by produceState(MonotonicClock.nowMillis()) {
        while (true) {
            delay(1_000)
            value = MonotonicClock.nowMillis()
        }
    }
    var query by rememberSaveable { mutableStateOf(filter.query) }
    var showStats by rememberSaveable { mutableStateOf(false) }
    var showChecklist by rememberSaveable { mutableStateOf(false) }

    // Scanning while this screen is open keeps the collection growing and lets the device sheet work for nearby devices.
    LifecycleResumeEffect(Unit) {
        nearby.onResume()
        onPauseOrDispose { nearby.stop() }
    }

    val analyzeTarget = ui.analyzing
    if (analyzeTarget != null) {
        BackHandler { ui.analyzing = null }
        io.github.tonyispht.devicealert.ui.nearby.AnalysisScreen(device = analyzeTarget, onClose = { ui.analyzing = null })
        return
    }
    val locateTarget = ui.locating
    if (locateTarget != null) {
        BackHandler { ui.locating = null }
        LocateScreen(viewModel = nearby, target = locateTarget, onClose = { ui.locating = null })
        return
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            NeonTopBar(
                title = { Text(stringResource(R.string.collection_title)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        val list = listing
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                Text(stringResource(R.string.collection_privacy), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
            }
            item {
                val ctx = LocalContext.current
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                var exporting by remember { mutableStateOf(false) }
                val exportSubject = stringResource(R.string.collection_export_subject)
                val exportTitle = stringResource(R.string.collection_export_csv)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(
                        enabled = !exporting && (list?.total ?: 0) > 0,
                        onClick = {
                            exporting = true
                            scope.launch {
                                try {
                                    val text = viewModel.csv()
                                    io.github.tonyispht.devicealert.ui.common.ShareFile.shareFile(
                                        ctx, "devicealert-collection.csv", "text/csv", text,
                                        exportSubject, exportTitle,
                                    )
                                } catch (e: Exception) {
                                    if (e is kotlin.coroutines.cancellation.CancellationException) throw e
                                } finally {
                                    exporting = false
                                }
                            }
                        },
                    ) { Text(stringResource(R.string.collection_export_csv)) }
                    Text(stringResource(R.string.collection_export_note), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
                }
            }
            item {
                NeonPanel(modifier = Modifier.fillMaxWidth().clickable { showStats = !showStats }, accent = Neon.Cyan) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val st = stats
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.collection_stats_title).uppercase(), style = MaterialTheme.typography.labelMedium, color = Neon.Cyan, modifier = Modifier.weight(1f))
                            Text(if (showStats) "−" else "+", color = Neon.Cyan)
                        }
                        if (st != null) {
                            Text(
                                stringResource(R.string.collection_stats_line, st.total, st.newThisWeek, st.groups),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (st.typesKnown > 0) {
                                Text(stringResource(R.string.collection_stats_types, st.typesCollected, st.typesKnown), style = MaterialTheme.typography.bodySmall)
                                LinearProgressIndicator(
                                    progress = { st.typesCollected.toFloat() / st.typesKnown },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = Neon.Green,
                                    trackColor = Neon.Line.copy(alpha = 0.4f),
                                )
                            }
                            if (showStats) {
                                if (st.otherTypes > 0) Text(stringResource(R.string.collection_stats_other, st.otherTypes), style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
                                SectionLabel(stringResource(R.string.collection_stats_by_category))
                                st.byCategory.forEach { (cat, n) ->
                                    Row(Modifier.fillMaxWidth()) {
                                        Text(cat?.label ?: stringResource(R.string.collection_stats_unrecognised), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                        Text("$n", style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
                                    }
                                }
                                TextButton(onClick = { showChecklist = !showChecklist }) {
                                    Text(stringResource(if (showChecklist) R.string.collection_checklist_hide else R.string.collection_checklist_show))
                                }
                            }
                        }
                    }
                }
            }
            if (showStats && showChecklist) {
                stats?.checklist?.forEach { group ->
                    item(key = "cl-${group.category.name}") {
                        Column(Modifier.padding(start = 6.dp)) {
                            SectionLabel(group.category.label, "${group.collected}/${group.items.size}")
                            group.items.forEach { i ->
                                Text(
                                    (if (i.collected) "✓ " else "☐ ") + i.type,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (i.collected) Neon.Green else Neon.TextDim,
                                )
                            }
                        }
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; viewModel.setQuery(it) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.collection_search_hint)) },
                )
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val o = options
                    FilterMenu(
                        label = stringResource(R.string.collection_filter_category),
                        selected = filter.category?.let { c -> DeviceCategory.entries.firstOrNull { it.name == c }?.label },
                        options = o?.categories?.map { (c, n) -> c.name to "${c.label} ($n)" }.orEmpty(),
                        onSelect = { v -> viewModel.setCategory(v?.let { DeviceCategory.parse(it) }) },
                    )
                    FilterMenu(
                        label = stringResource(R.string.collection_filter_type),
                        selected = filter.type,
                        options = o?.types?.map { it.value to "${it.value} (${it.count})" }.orEmpty(),
                        onSelect = viewModel::setType,
                    )
                    FilterMenu(
                        label = stringResource(R.string.collection_filter_vendor),
                        selected = filter.vendor,
                        options = o?.vendors?.map { it.value to "${it.value} (${it.count})" }.orEmpty(),
                        onSelect = viewModel::setVendor,
                    )
                    FilterChip(
                        selected = filter.favoritesOnly,
                        onClick = { viewModel.setFavoritesOnly(!filter.favoritesOnly) },
                        label = { Text(stringResource(R.string.collection_filter_favorites)) },
                    )
                    FilterChip(
                        selected = filter.showGroups,
                        onClick = { viewModel.setShowGroups(!filter.showGroups) },
                        label = { Text(stringResource(R.string.collection_filter_groups)) },
                    )
                    if (filter.active) {
                        TextButton(onClick = { query = ""; viewModel.setQuery(""); viewModel.clearFilters() }) {
                            Text(stringResource(R.string.collection_filter_clear))
                        }
                    }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
                    Text(stringResource(R.string.collection_sort_label), style = MaterialTheme.typography.labelMedium, color = Neon.TextDim, modifier = Modifier.padding(top = 10.dp, end = 2.dp))
                    CollectionSort.entries.forEach { s ->
                        FilterChip(selected = sort == s, onClick = { viewModel.setSort(s) }, label = { Text(stringResource(sortLabel(s))) })
                    }
                }
            }
            if (list == null) return@LazyColumn
            item {
                SectionLabel(
                    stringResource(R.string.collection_title),
                    if (filter.active) stringResource(R.string.collection_count_filtered, list.items.size, list.total)
                    else stringResource(R.string.collection_count_all, list.total),
                )
            }
            if (list.total == 0) {
                item { Text(stringResource(R.string.collection_empty), style = MaterialTheme.typography.bodyMedium, color = Neon.TextDim) }
            } else if (list.items.isEmpty()) {
                item { Text(stringResource(R.string.collection_no_match), style = MaterialTheme.typography.bodyMedium, color = Neon.TextDim) }
            }
            items(list.items, key = { it.address }) { r ->
                CollectionRow(
                    record = r,
                    display = list.display[r.address].orEmpty(),
                    wallNow = System.currentTimeMillis(),
                    onClick = {
                        val here = if (r.isGroup) null else nearby.nearbyNow(r.address)
                        if (here != null) ui.picked = here else onOpenDetail(r.address)
                    },
                    onLongClick = { onOpenDetail(r.address) },
                    onToggleFavorite = { viewModel.toggleFavorite(r) },
                )
            }
        }
    }
    NearbyDialogs(nearby, ui, entries, now, onPickDevice)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CollectionRow(
    record: CollectionRecord,
    display: String,
    wallNow: Long,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    NeonPanel(modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Row(Modifier.padding(start = 6.dp, top = 6.dp, bottom = 6.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            io.github.tonyispht.devicealert.ui.common.CategoryIcon(record.category?.let { DeviceCategory.parse(it) } ?: DeviceCategory.of(record.type), Modifier.padding(end = 6.dp))
            Column(Modifier.weight(1f)) {
                Text(display.ifBlank { stringResource(R.string.collection_unnamed) }, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                val what = listOfNotNull(record.type ?: record.title, record.vendor, record.model).distinct().joinToString(" · ")
                if (what.isNotEmpty()) Text(what, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                val seen = ago(wallNow, record.lastSeenMillis)
                Text(
                    if (record.isGroup) stringResource(R.string.collection_row_group, record.peakAtOnce, record.daysSeen, seen)
                    else stringResource(R.string.collection_row_meta, record.daysSeen, record.sightings, seen),
                    style = MaterialTheme.typography.labelSmall,
                    color = Neon.TextDim,
                )
            }
            val label = stringResource(if (record.favorite) R.string.collection_fav_remove else R.string.collection_fav_add)
            TextButton(onClick = onToggleFavorite, modifier = Modifier.semantics { contentDescription = label }) {
                Text(if (record.favorite) "★" else "☆", color = if (record.favorite) Neon.Green else Neon.TextDim, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun FilterMenu(label: String, selected: String?, options: List<Pair<String, String>>, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected != null,
            onClick = { open = true },
            label = { Text(if (selected != null) "$label: $selected" else label, maxLines = 1) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.collection_filter_any)) }, onClick = { onSelect(null); open = false })
            options.forEach { (value, shown) ->
                DropdownMenuItem(text = { Text(shown) }, onClick = { onSelect(value); open = false })
            }
        }
    }
}
