package io.github.tonyispht.devicealert.ui.nearby

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.platform.LocalContext
import io.github.tonyispht.devicealert.core.devicedb.AdvDecoder
import io.github.tonyispht.devicealert.core.devicedb.RawAdv
import io.github.tonyispht.devicealert.scan.GattReader
import io.github.tonyispht.devicealert.scan.GattResult
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import io.github.tonyispht.devicealert.ui.common.InfoTip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.tonyispht.devicealert.core.DeviceName
import io.github.tonyispht.devicealert.core.DeviceNames
import io.github.tonyispht.devicealert.ui.common.PulseDot
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentity
import io.github.tonyispht.devicealert.core.devicedb.Confidence
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.DeviceMatcher
import io.github.tonyispht.devicealert.core.AppleGrouping
import io.github.tonyispht.devicealert.core.DeviceCategory
import io.github.tonyispht.devicealert.core.DeviceRule
import io.github.tonyispht.devicealert.core.TrackerWatch
import io.github.tonyispht.devicealert.core.GeigerModel
import io.github.tonyispht.devicealert.core.MatchType
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.core.NearbySortMode
import io.github.tonyispht.devicealert.core.Observation
import io.github.tonyispht.devicealert.core.WatchEntry
import io.github.tonyispht.devicealert.scan.NearbyDevice
import io.github.tonyispht.devicealert.scan.NearbyStatus
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.common.NeonTopBar
import io.github.tonyispht.devicealert.ui.common.SignalBars
import io.github.tonyispht.devicealert.ui.common.heatColor
import io.github.tonyispht.devicealert.ui.theme.Neon
import kotlinx.coroutines.delay

/** Selection state shared by the list and its sheets. */
class NearbyUiState {
    var picked by mutableStateOf<NearbyDevice?>(null)
    var locating by mutableStateOf<NearbyDevice?>(null)
    var analyzing by mutableStateOf<NearbyDevice?>(null)
    var radar by mutableStateOf(false)
    var guard by mutableStateOf(false)
    var clusters by mutableStateOf(false)
    var safety by mutableStateOf(false)
    var removing by mutableStateOf<WatchEntry?>(null)
}

@Composable
fun rememberNearbyUiState(): NearbyUiState = remember { NearbyUiState() }

/** Status line with Pause and a Filters toggle; sort, hide-unnamed and rescan live in the collapsible part. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NearbyControls(viewModel: NearbyViewModel, count: Int) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()
    val hideUnnamed by viewModel.hideUnnamed.collectAsStateWithLifecycle()
    val category by viewModel.category.collectAsStateWithLifecycle()
    val categoryCounts by viewModel.categoryCounts.collectAsStateWithLifecycle()
    val paused by viewModel.paused.collectAsStateWithLifecycle()
    val groupApple by viewModel.groupApple.collectAsStateWithLifecycle()
    val groupRotating by viewModel.groupRotating.collectAsStateWithLifecycle()
    val singleLine by viewModel.singleLine.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    val chipText = MaterialTheme.typography.labelMedium
    val exportContext = LocalContext.current
    val exportScope = androidx.compose.runtime.rememberCoroutineScope()
    fun share(json: Boolean) {
        val now = io.github.tonyispht.devicealert.core.MonotonicClock.nowMillis()
        val log = (exportContext.applicationContext as io.github.tonyispht.devicealert.DeviceAlertApp).container.signalLog
        val rows = viewModel.devices.value.map { d ->
            io.github.tonyispht.devicealert.core.signal.ExportRow(
                d.address, d.name, d.rssi,
                io.github.tonyispht.devicealert.core.signal.Distance.feet(log.smooth(d.address) ?: d.rssi.toDouble(), d.txPower),
                d.txPower, d.manufacturerHex.keys.sorted(), d.serviceUuids,
                (now - d.firstSeenMillis) / 1000, (now - d.lastSeenMillis) / 1000,
            )
        }
        val text = if (json) io.github.tonyispht.devicealert.core.signal.SightingExport.toJson(rows, java.time.Instant.now().toString())
        else io.github.tonyispht.devicealert.core.signal.SightingExport.toCsv(rows)
        exportScope.launch {
            io.github.tonyispht.devicealert.ui.common.ShareFile.shareFile(
                exportContext, if (json) "nearby-devices.json" else "nearby-devices.csv", if (json) "application/json" else "text/csv",
                text, "Nearby devices", "Share nearby devices",
            )
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!paused && status == NearbyStatus.SCANNING) PulseDot(Neon.Green, 7.dp)
            Text(
                (if (paused) stringResource(R.string.nearby_paused) else stringResource(statusText(status))),
                style = MaterialTheme.typography.labelSmall,
                color = if (paused) Color(0xFFFFE600) else Neon.TextDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(stringResource(R.string.nearby_found, count), style = MaterialTheme.typography.labelMedium, color = Neon.Cyan)
            InfoTip(stringResource(R.string.tip_nearby_list), title = stringResource(R.string.nearby_found, count))
            FilterChip(selected = paused, onClick = { viewModel.setPaused(!paused) }, label = { Text(stringResource(if (paused) R.string.nearby_resume else R.string.nearby_pause), style = chipText) })
            FilterChip(
                selected = expanded,
                onClick = { expanded = !expanded },
                label = { Text(stringResource(R.string.nearby_filters) + if (expanded) " ▴" else " ▾", style = chipText) },
            )
        }
        AnimatedVisibility(visible = expanded) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = singleLine, onClick = { viewModel.setSingleLine(!singleLine) }, label = { Text(stringResource(R.string.nearby_single_line), style = chipText) })
                FilterChip(selected = sortMode == NearbySortMode.SIGNAL, onClick = { viewModel.setSortMode(NearbySortMode.SIGNAL) }, label = { Text(stringResource(R.string.nearby_sort_signal), style = chipText) })
                FilterChip(selected = sortMode == NearbySortMode.NEWEST, onClick = { viewModel.setSortMode(NearbySortMode.NEWEST) }, label = { Text(stringResource(R.string.nearby_sort_newest), style = chipText) })
                FilterChip(selected = sortMode == NearbySortMode.NAME, onClick = { viewModel.setSortMode(NearbySortMode.NAME) }, label = { Text(stringResource(R.string.nearby_sort_name), style = chipText) })
                FilterChip(selected = hideUnnamed, onClick = { viewModel.setHideUnnamed(!hideUnnamed) }, label = { Text(stringResource(R.string.nearby_hide_unnamed), style = chipText) })
                FilterChip(selected = groupApple, onClick = { viewModel.setGroupApple(!groupApple) }, label = { Text(stringResource(R.string.nearby_group_apple), style = chipText) })
                FilterChip(selected = false, onClick = { share(true) }, label = { Text("Share JSON", style = chipText) })
                FilterChip(selected = false, onClick = { share(false) }, label = { Text("Share CSV", style = chipText) })
                FilterChip(selected = groupRotating, onClick = { viewModel.setGroupRotating(!groupRotating) }, label = { Text("Group rotating", style = chipText) })
                FilterChip(selected = category == null, onClick = { viewModel.setCategory(null) }, label = { Text(stringResource(R.string.nearby_all_types), style = chipText) })
                DeviceCategory.entries.filter { categoryCounts.containsKey(it) || it == category }.forEach { c ->
                    FilterChip(
                        selected = category == c,
                        onClick = { viewModel.setCategory(if (category == c) null else c) },
                        label = { Text("${c.label} ${categoryCounts[c] ?: 0}", style = chipText) },
                    )
                }
                OutlinedButton(onClick = viewModel::rescan, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp), modifier = Modifier.height(32.dp)) {
                    Text(stringResource(R.string.nearby_rescan), style = chipText)
                }
            }
        }
    }
}

/**
 * One device in the main list, at most two lines of small text: type icon, signal bars, the device's name
 * (line 1), its tags and when it was last heard (line 2), dBm, and the read / locate / ring buttons.
 * Address, maker and other details are in the device's sheet (tap the row).
 */
@Composable
fun CompactDeviceRow(
    device: NearbyDevice,
    identity: DeviceIdentity,
    customName: String?,
    linkedCount: Int,
    tracker: Boolean,
    isNew: Boolean,
    watched: Boolean,
    now: Long,
    @Suppress("UNUSED_PARAMETER") model: String? = null,
    actions: DeviceActions? = null,
    onLocate: () -> Unit = {},
    mine: Boolean = false,
    onClick: () -> Unit,
) {
    val strength = GeigerModel.strength(device.rssi.toDouble())
    val heat = heatColor(strength)
    val inferred = device.name.isNullOrBlank()
    val title = customName ?: device.name ?: identity.title ?: stringResource(R.string.nearby_device_unnamed)
    val tags = listOfNotNull(
        if (tracker) stringResource(R.string.nearby_tracker_badge) to Color(0xFFFFE600) else null,
        if (isNew) stringResource(R.string.nearby_new_badge) to Neon.Green else null,
        if (linkedCount > 0) stringResource(R.string.nearby_linked_badge, linkedCount) to Neon.Cyan else null,
        if (watched) stringResource(R.string.nearby_watched) to Neon.Magenta else null,
        if (mine) stringResource(R.string.nearby_mine_badge) to Neon.TextDim else null,
    )
    val secondLine = androidx.compose.ui.text.buildAnnotatedString {
        tags.forEach { (text, color) ->
            withStyle(androidx.compose.ui.text.SpanStyle(color = color, fontWeight = FontWeight.Bold)) { append(text) }
            append("  ")
        }
        withStyle(androidx.compose.ui.text.SpanStyle(color = Neon.TextDim)) { append(ago(now, device.lastSeenMillis)) }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .background(Neon.Panel.copy(alpha = 0.75f))
            .clickable(onClick = onClick),
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawRect(if (watched) Neon.Magenta else heat, size = Size(2.dp.toPx(), size.height))
        }
        Row(
            Modifier.padding(start = 6.dp, end = 2.dp, top = 2.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            io.github.tonyispht.devicealert.ui.common.CategoryIcon(DeviceCategory.of(identity.type))
            SignalBars(device.rssi)
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 15.sp),
                    fontWeight = FontWeight.Bold,
                    color = if (customName != null) Neon.Green else if (inferred && identity.title != null) Neon.Cyan else Neon.Text,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    secondLine,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                "${device.rssi}",
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                fontWeight = FontWeight.Bold,
                color = heat,
            )
            if (actions != null) DeviceActionIcons(device, identity, actions, onLocate)
        }
        Canvas(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp)) {
            drawRect(Neon.Line.copy(alpha = 0.3f))
            drawRect(heat, size = Size(size.width * strength, size.height))
        }
    }
}

/** The details sheet, remove confirmation and locate hook for the selected device. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NearbyDialogs(
    viewModel: NearbyViewModel,
    ui: NearbyUiState,
    entries: List<WatchEntry>,
    now: Long,
    onPick: (MatchType, String, String) -> Unit,
    actions: DeviceActions = rememberDeviceActions(viewModel),
) {
    // A finished "read details" opens the device sheet, where the values are shown, like Locate opens its own screen.
    val readReady = actions.readReady
    LaunchedEffect(readReady) {
        if (readReady != null) {
            if (ui.locating == null && ui.picked?.address != readReady.address) ui.picked = readReady
            actions.readReady = null
        }
    }
    ui.picked?.let { start ->
        val live by remember(start.address) { viewModel.live(start.address) }.collectAsStateWithLifecycle(initialValue = start)
        val device = live ?: start
        val revision by viewModel.identifierRevision.collectAsStateWithLifecycle()
        val modelNow by viewModel.resolvedModels.collectAsStateWithLifecycle()
        val identity = remember(device, revision, modelNow[device.address]) { viewModel.identify(device) }
        val allNames by viewModel.names.collectAsStateWithLifecycle()
        val custom = allNames.find(device.address, device.name)
        val linkedMap by viewModel.linked.collectAsStateWithLifecycle()
        val linkedRows = linkedMap[device.address].orEmpty().map { it to viewModel.identify(it) }
        val flaggedTrackers by viewModel.trackers.collectAsStateWithLifecycle()
        val ignoredSet by viewModel.ignored.collectAsStateWithLifecycle()
        val resolvedModels by viewModel.resolvedModels.collectAsStateWithLifecycle()
        val mine = ignoredSet.contains(device.address)
        ModalBottomSheet(
            onDismissRequest = { ui.picked = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Neon.Panel,
            contentColor = Neon.Text,
            dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle(color = Neon.Cyan.copy(alpha = 0.5f)) },
        ) {
            DeviceSheet(
                device = device,
                identity = identity,
                model = resolvedModels[device.address],
                onRead = { name, model -> viewModel.saveRead(device.address, name, model) },
                suggestions = remember(device.address, device.name, device.manufacturerHex, device.serviceUuids, revision, modelNow[device.address]) { viewModel.suggest(device) },
                patterns = remember(device.address, device.name, device.manufacturerHex, device.serviceUuids) { viewModel.teachPatterns(device) },
                onTeach = { pattern, type, model -> viewModel.teach(pattern, type, model) },
                custom = custom,
                linkedRows = linkedRows,
                onSaveName = { byAddress, text -> viewModel.nameDevice(device, byAddress, text) },
                onClearName = { entry -> viewModel.clearName(entry) },
                inRange = live != null,
                matches = matchesFor(device, entries, identity),
                tracker = device.address in flaggedTrackers,
                mine = mine,
                onHide = {
                    viewModel.hideDevice(device.address, custom?.name ?: device.name ?: identity.title ?: "")
                    ui.picked = null
                },
                hideName = (custom?.name ?: device.name)?.takeIf { it.isNotBlank() },
                hideType = identity.type?.takeIf { it.isNotBlank() },
                onHideRule = { rule ->
                    viewModel.addHideRule(rule)
                    ui.picked = null
                },
                onToggleMine = {
                    if (mine) viewModel.unmarkMine(device.address)
                    else viewModel.markMine(device.address, custom?.name ?: device.name ?: identity.title ?: "")
                },
                onAddRule = { rule -> ui.picked = null; onPick(MatchType.DEVICE_RULE, rule.encode(), custom?.name ?: rule.value) },
                now = now,
                onLocate = { actions.stopRing(); ui.picked = null; ui.locating = device },
                onAnalyze = { ui.picked = null; ui.analyzing = device },
                actions = actions,
                canRing = actions.canRing(device, identity),
                onAddAddress = { ui.picked = null; onPick(MatchType.MAC, device.address, custom?.name ?: device.name ?: identity.title ?: "") },
                onAddName = { name -> ui.picked = null; onPick(MatchType.NAME, name, custom?.name ?: name) },
                onRemove = { ui.removing = it },
            )
        }
    }
    ui.removing?.let { entry ->
        AlertDialog(
            onDismissRequest = { ui.removing = null },
            title = { Text(stringResource(R.string.nearby_remove_title, entry.label)) },
            text = { Text(stringResource(R.string.nearby_remove_text), style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                TextButton(onClick = { viewModel.removeEntry(entry.id); ui.removing = null }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { ui.removing = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

internal fun matchesFor(device: NearbyDevice, entries: List<WatchEntry>, identity: DeviceIdentity? = null): List<WatchEntry> =
    DeviceMatcher.matchingEntries(
        entries,
        Observation(
            address = device.address, scanRecordName = device.name, cachedName = null, rssi = device.rssi,
            identityTitle = identity?.title, identityVendor = identity?.vendor, identityType = identity?.type,
        ),
    )

internal fun ago(now: Long, then: Long): String {
    val s = ((now - then) / 1000).coerceAtLeast(0)
    return when {
        s < 2 -> "now"
        s < 60 -> "${s}s ago"
        else -> "${s / 60}m ago"
    }
}

@Composable
private fun DeviceSheet(
    device: NearbyDevice,
    identity: DeviceIdentity,
    custom: DeviceName?,
    linkedRows: List<Pair<NearbyDevice, DeviceIdentity>>,
    onSaveName: (Boolean, String) -> Unit,
    onClearName: (DeviceName) -> Unit,
    inRange: Boolean,
    matches: List<WatchEntry>,
    tracker: Boolean,
    mine: Boolean,
    onToggleMine: () -> Unit,
    onHide: () -> Unit,
    hideName: String? = null,
    hideType: String? = null,
    onHideRule: (io.github.tonyispht.devicealert.core.HideRule) -> Unit = {},
    onAddRule: (DeviceRule) -> Unit,
    now: Long,
    onLocate: () -> Unit,
    onAnalyze: () -> Unit = {},
    onAddAddress: () -> Unit,
    onAddName: (String) -> Unit,
    onRemove: (WatchEntry) -> Unit,
    actions: DeviceActions,
    canRing: Boolean,
    suggestions: List<io.github.tonyispht.devicealert.core.devicedb.DeviceSuggestion> = emptyList(),
    model: String? = null,
    onRead: (String?, String?) -> Unit = { _, _ -> },
    patterns: List<io.github.tonyispht.devicealert.core.RulePattern> = emptyList(),
    onTeach: (io.github.tonyispht.devicealert.core.RulePattern, String, String) -> Unit = { _, _, _ -> },
) {
    val strength = GeigerModel.strength(device.rssi.toDouble())
    val heat = heatColor(strength)
    var editing by rememberSaveable(device.address) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    custom?.name ?: device.name ?: stringResource(R.string.nearby_device_unnamed),
                    style = MaterialTheme.typography.titleLarge,
                    color = Neon.Green,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(device.address, device.name?.takeIf { custom != null }).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = Neon.TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = { editing = !editing }) { Text(stringResource(R.string.nearby_name_edit)) }
        }
        AnimatedVisibility(visible = editing) { NameEditor(device, custom, onSaveName, onClearName) }

        NeonPanel(Modifier.fillMaxWidth(), accent = Neon.Cyan) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.nearby_sheet_identity_short).uppercase(), style = MaterialTheme.typography.labelSmall, color = Neon.Cyan)
                    val notes = (listOf(stringResource(R.string.nearby_sheet_identity_note)) + identity.clues.map { "• $it" }).joinToString("\n\n")
                    InfoTip(notes, title = stringResource(R.string.nearby_sheet_identity))
                }
                val title = identity.title
                if (title == null) {
                    Text(stringResource(R.string.nearby_sheet_identity_none), style = MaterialTheme.typography.bodyMedium, color = Neon.TextDim)
                } else {
                    Text(
                        title + identity.confidence?.let { " (" + stringResource(if (it == Confidence.KNOWN) R.string.nearby_conf_known else R.string.nearby_conf_likely) + ")" }.orEmpty(),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    val extra = listOfNotNull(identity.type?.takeIf { it != title }, identity.vendor?.takeIf { it != title }).joinToString(" · ")
                    if (extra.isNotEmpty()) Text(extra, style = MaterialTheme.typography.labelMedium, color = Neon.TextDim)
                }
            }
        }

        WhatIsThis(device, identity, suggestions, patterns, onTeach)

        DeviceDataPanels(device, actions)

        NeonPanel(Modifier.fillMaxWidth(), accent = heat) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SignalBars(device.rssi)
                    Text("${device.rssi} dBm", style = MaterialTheme.typography.titleMedium, color = heat)
                    Text(stringResource(heatLabel(GeigerModel.heat(strength))), style = MaterialTheme.typography.labelMedium, color = Neon.TextDim, modifier = Modifier.weight(1f))
                    InfoTip(stringResource(R.string.nearby_sheet_distance_note))
                }
                Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                    drawRect(Neon.Line.copy(alpha = 0.35f))
                    drawRect(heat, size = Size(size.width * strength, size.height))
                }
                val container = (LocalContext.current.applicationContext as io.github.tonyispht.devicealert.DeviceAlertApp).container
                val smooth = container.signalLog.smooth(device.address) ?: device.rssi.toDouble()
                val feet = io.github.tonyispht.devicealert.core.signal.Distance.feet(smooth, device.txPower)
                val level = container.trendBook.level(device.address)
                Text(
                    "About " + io.github.tonyispht.devicealert.core.signal.Distance.formatBand(feet) + " · " +
                        io.github.tonyispht.devicealert.core.signal.TrendBook.arrows(level) + " " + io.github.tonyispht.devicealert.core.signal.TrendBook.words(level),
                    style = MaterialTheme.typography.labelMedium, color = Neon.Cyan,
                )
                Text(
                    if (inRange) stringResource(R.string.nearby_sheet_times, ago(now, device.firstSeenMillis), ago(now, device.lastSeenMillis))
                    else stringResource(R.string.nearby_sheet_gone, ago(now, device.lastSeenMillis)),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (inRange) Neon.TextDim else MaterialTheme.colorScheme.error,
                )
            }
        }

        if (tracker) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.nearby_tracker_short), style = MaterialTheme.typography.labelLarge, color = Color(0xFFFFE600), modifier = Modifier.weight(1f))
                InfoTip(stringResource(R.string.nearby_tracker_note))
            }
        }
        if (tracker || mine || TrackerWatch.isTracker(identity)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onToggleMine, modifier = Modifier.weight(1f)) {
                    Text(stringResource(if (mine) R.string.nearby_mine_undo else R.string.nearby_mine))
                }
                InfoTip(stringResource(R.string.nearby_mine_note), title = stringResource(R.string.nearby_mine))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onHide, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.nearby_hide)) }
            InfoTip(stringResource(R.string.nearby_hide_note), title = stringResource(R.string.nearby_hide))
        }
        if (hideName != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { onHideRule(io.github.tonyispht.devicealert.core.HideRule(io.github.tonyispht.devicealert.core.HideKind.NAME, hideName)) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.nearby_hide_name, hideName), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                InfoTip(stringResource(R.string.nearby_hide_rule_note), title = stringResource(R.string.nearby_hide_name, hideName))
            }
        }
        val hideCategory = DeviceCategory.of(hideType)?.takeIf { it != DeviceCategory.OTHER }
        if (hideCategory != null) {
            OutlinedButton(
                onClick = { onHideRule(io.github.tonyispht.devicealert.core.HideRule(io.github.tonyispht.devicealert.core.HideKind.CATEGORY, hideCategory.name)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.nearby_hide_category, hideCategory.label.lowercase()), maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        if (hideType != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { onHideRule(io.github.tonyispht.devicealert.core.HideRule(io.github.tonyispht.devicealert.core.HideKind.TYPE, hideType)) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.nearby_hide_type, hideType), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                InfoTip(stringResource(R.string.nearby_hide_rule_note), title = stringResource(R.string.nearby_hide_type, hideType))
            }
        }
        if (linkedRows.isNotEmpty()) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.nearby_linked_title), style = MaterialTheme.typography.labelLarge, color = Neon.Cyan, modifier = Modifier.weight(1f))
                    InfoTip(stringResource(R.string.nearby_linked_note))
                }
                linkedRows.forEach { (d, id) ->
                    Text("• ${id.title ?: d.address} · ${d.rssi} dBm", style = MaterialTheme.typography.labelMedium, color = Neon.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onLocate, enabled = inRange, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.nearby_sheet_locate).uppercase(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (canRing) {
                val ringingHere = actions.ringing == device.address
                OutlinedButton(
                    onClick = { actions.toggleRing(device) },
                    enabled = inRange && actions.ringBusy == null,
                ) { Text(stringResource(if (ringingHere) R.string.locate_ring_stop else R.string.locate_ring).uppercase()) }
                InfoTip(stringResource(R.string.nearby_ring_note), title = stringResource(R.string.locate_ring))
            }
        }
        if (device.connectable) LiveDataPanel(device.address)
        OutlinedButton(onClick = onAnalyze, modifier = Modifier.fillMaxWidth()) { Text("ANALYSIS: SIGNAL, PACKETS AND BYTES", maxLines = 1, overflow = TextOverflow.Ellipsis) }
        actions.note(device.address)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Neon.Cyan) }

        if (matches.isEmpty()) {
            Text(stringResource(R.string.nearby_sheet_not_watched), style = MaterialTheme.typography.titleSmall)
            ActionWithTip(stringResource(R.string.nearby_pick_by_address), stringResource(R.string.nearby_pick_address_warning), onAddAddress)
            val name = device.name
            if (name != null) {
                ActionWithTip(stringResource(R.string.nearby_pick_by_name), stringResource(R.string.nearby_pick_name_warning)) { onAddName(name) }
            }
            val ruleTitle = identity.title
            val ruleVendor = identity.vendor
            val ruleCategory = DeviceCategory.of(identity.type)
            val companies = device.manufacturerHex.keys.sorted()
            if (companies.isNotEmpty() || device.serviceUuids.isNotEmpty()) {
                Text("Watch by what it advertises", style = MaterialTheme.typography.titleSmall)
                companies.take(3).forEach { co ->
                    OutlinedButton(onClick = { onAddRule(DeviceRule(false, "%04x".format(co), co, special = DeviceRule.COMPANY)) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Any device with company id 0x%04X".format(co), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                device.serviceUuids.take(3).forEach { u ->
                    OutlinedButton(onClick = { onAddRule(DeviceRule(false, u.lowercase(), null, special = DeviceRule.UUID)) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Any device with service $u", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (ruleTitle != null || ruleVendor != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.nearby_rule_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    InfoTip(stringResource(R.string.nearby_rule_note), title = stringResource(R.string.nearby_rule_title))
                }
                if (ruleTitle != null) {
                    OutlinedButton(onClick = { onAddRule(DeviceRule(false, ruleTitle, companyOf(device))) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.nearby_rule_type, ruleTitle), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (ruleCategory != null) {
                    OutlinedButton(onClick = { onAddRule(DeviceRule(false, ruleCategory.name, companyOf(device), byCategory = true)) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.nearby_rule_category, ruleCategory.label), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (ruleVendor != null && ruleVendor != ruleTitle) {
                    OutlinedButton(onClick = { onAddRule(DeviceRule(true, ruleVendor, companyOf(device))) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.nearby_rule_vendor, ruleVendor), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else {
            Text(stringResource(R.string.nearby_sheet_watched), style = MaterialTheme.typography.titleSmall, color = Neon.Magenta)
            matches.forEach { entry ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(entry.label + " · " + entry.matchValue, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    OutlinedButton(onClick = { onRemove(entry) }) { Text(stringResource(R.string.nearby_sheet_remove)) }
                }
            }
        }
    }
}

/** The company id a rule can use as a hardware filter: Apple if present, else the first one advertised. */
private fun companyOf(device: NearbyDevice): Int? =
    device.manufacturerHex.keys.let { if (AppleGrouping.APPLE_COMPANY_ID in it) AppleGrouping.APPLE_COMPANY_ID else it.minOrNull() }

/** An outlined action with its warning behind a "?". */
@Composable
private fun ActionWithTip(label: String, tip: String, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = onClick, modifier = Modifier.weight(1f)) { Text(label) }
        InfoTip(tip, title = label)
    }
}

/** Lets the user give the device a name of their own, for this address or for this advertised name. */
@Composable
private fun NameEditor(device: NearbyDevice, custom: DeviceName?, onSave: (Boolean, String) -> Unit, onClear: (DeviceName) -> Unit) {
    var text by rememberSaveable(device.address) { mutableStateOf(custom?.name.orEmpty()) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(DeviceNames.MAX_NAME_LENGTH) },
            label = { Text(stringResource(R.string.nearby_name_label)) },
            trailingIcon = { InfoTip(stringResource(R.string.nearby_name_note)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { onSave(true, text) },
                enabled = text.isNotBlank(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.nearby_name_save_address), style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = TextAlign.Center) }
            OutlinedButton(
                onClick = { onSave(false, text) },
                enabled = text.isNotBlank() && !device.name.isNullOrBlank(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.nearby_name_save_name), style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = TextAlign.Center) }
        }
        if (custom != null) {
            TextButton(onClick = { onClear(custom); text = "" }, modifier = Modifier.align(Alignment.End), contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text(stringResource(R.string.nearby_name_clear), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

internal fun heatLabel(heat: Int): Int = when (heat) {
    4 -> R.string.locate_heat_4
    3 -> R.string.locate_heat_3
    2 -> R.string.locate_heat_2
    1 -> R.string.locate_heat_1
    else -> R.string.locate_heat_0
}

internal fun statusText(status: NearbyStatus): Int = when (status) {
    NearbyStatus.IDLE -> R.string.nearby_status_idle
    NearbyStatus.SCANNING -> R.string.nearby_status_scanning
    NearbyStatus.PERMISSION_MISSING -> R.string.nearby_status_permission
    NearbyStatus.BLUETOOTH_OFF -> R.string.nearby_status_bluetooth
    NearbyStatus.LOCATION_OFF -> R.string.nearby_status_location
    NearbyStatus.RATE_LIMITED -> R.string.nearby_status_rate
    NearbyStatus.FAILED -> R.string.nearby_status_failed
}

/** Decoded readings, the raw advertisement, and the optional "connect and read" for one device. */
@Composable
private fun DeviceDataPanels(device: NearbyDevice, actions: DeviceActions) {
    val context = LocalContext.current
    val readings = remember(device.manufacturerHex, device.serviceDataHex, device.name) { AdvDecoder.decode(device.manufacturerHex, device.serviceDataHex, device.name) }
    var showRaw by rememberSaveable(device.address) { mutableStateOf(false) }
    val gatt = actions.result(device.address)
    val reading = actions.isReading(device.address)

    if (readings.isNotEmpty()) {
        NeonPanel(Modifier.fillMaxWidth(), accent = Neon.Green) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.data_readings).uppercase(), style = MaterialTheme.typography.labelSmall, color = Neon.Green, modifier = Modifier.weight(1f))
                    InfoTip(stringResource(R.string.data_readings_note), title = stringResource(R.string.data_readings))
                }
                readings.forEach { r ->
                    Row {
                        Text(r.label, style = MaterialTheme.typography.labelMedium, color = Neon.TextDim, modifier = Modifier.weight(0.45f))
                        Text(r.value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.55f))
                    }
                }
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { showRaw = !showRaw }, modifier = Modifier.weight(1f)) {
            Text(stringResource(if (showRaw) R.string.data_raw_hide else R.string.data_raw_show))
        }
        OutlinedButton(
            enabled = !reading && device.connectable,
            onClick = { actions.read(device) },
            modifier = Modifier.weight(1f),
        ) { Text(stringResource(if (reading) R.string.data_gatt_reading else R.string.data_gatt_read)) }
        InfoTip(stringResource(R.string.data_gatt_note), title = stringResource(R.string.data_gatt_read))
    }

    AnimatedVisibility(visible = showRaw) {
        val text = remember(device.rawHex, device.manufacturerHex, device.serviceDataHex, device.serviceUuids, device.name) {
            RawAdv.text(device.name, device.manufacturerHex, device.serviceUuids, device.serviceDataHex, device.txPower, device.flags, device.rawHex)
        }
        NeonPanel(Modifier.fillMaxWidth(), accent = Neon.Line) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text(text, style = MaterialTheme.typography.labelSmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace), color = Neon.Text)
                TextButton(onClick = {
                    val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("advert", device.address + "\n" + text))
                }) { Text(stringResource(R.string.data_raw_copy)) }
            }
        }
    }

    gatt?.let { result ->
        NeonPanel(Modifier.fillMaxWidth(), accent = Neon.Cyan) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                when (result) {
                    is GattResult.Failure -> Text(result.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    is GattResult.Success -> {
                        Text(stringResource(R.string.data_gatt_title).uppercase(), style = MaterialTheme.typography.labelSmall, color = Neon.Cyan)
                        result.items.forEach { i ->
                            Row {
                                Text(i.label ?: ("${i.service}/${i.characteristic}"), style = MaterialTheme.typography.labelMedium, color = Neon.TextDim, modifier = Modifier.weight(0.45f))
                                Text(i.value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.55f))
                            }
                        }
                        Text(stringResource(R.string.data_gatt_services, result.services.joinToString(", ")), style = MaterialTheme.typography.labelSmall, color = Neon.TextDim)
                    }
                }
            }
        }
    }
}


/** "What's this device?": the closest matches in the bundled database with the reason for each, and a button that opens a web search. */
@Composable
private fun WhatIsThis(
    device: NearbyDevice,
    identity: DeviceIdentity,
    suggestions: List<io.github.tonyispht.devicealert.core.devicedb.DeviceSuggestion>,
    patterns: List<io.github.tonyispht.devicealert.core.RulePattern>,
    onTeach: (io.github.tonyispht.devicealert.core.RulePattern, String, String) -> Unit,
) {
    val context = LocalContext.current
    var open by rememberSaveable(device.address) { mutableStateOf(false) }
    NeonPanel(Modifier.fillMaxWidth(), accent = Neon.Magenta) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("WHAT'S THIS DEVICE?", style = MaterialTheme.typography.labelSmall, color = Neon.Magenta, modifier = Modifier.weight(1f))
                TextButton(onClick = { open = !open }) { Text(if (open) "Hide" else "Show matches") }
            }
            if (open) {
                if (suggestions.isEmpty()) {
                    Text("Nothing in the bundled database fits this device. It may be a phone or computer using a random address, or a product the database does not cover.", style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
                }
                suggestions.forEach { sug ->
                    Column {
                        Text(sug.title + " · " + sug.score + "%", style = MaterialTheme.typography.bodyMedium)
                        Text(sug.reason + (if (sug.model != null) " · " + sug.type else ""), style = MaterialTheme.typography.labelMedium, color = Neon.TextDim)
                    }
                }
                Text("Matches come from the database that ships with the app and never leave the phone. A match is a guess from what the device broadcasts, not proof.", style = MaterialTheme.typography.labelSmall, color = Neon.TextDim)
                OutlinedButton(
                    onClick = {
                        val q = listOfNotNull(device.name, identity.vendor, identity.title, "Bluetooth device").distinct().joinToString(" ")
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://duckduckgo.com/?q=" + android.net.Uri.encode(q)))
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Search the web for this") }
                TeachBox(identity, patterns, onTeach)
                Text("That button only opens your browser with a search. The app sends nothing on its own, and never sends the device address.", style = MaterialTheme.typography.labelSmall, color = Neon.TextDim)
            }
        }
    }
}


/** "Teach the app": pick which clue recognizes this kind of device and say what it is. Saved rules apply to every device that matches. */
@Composable
private fun TeachBox(
    identity: DeviceIdentity,
    patterns: List<io.github.tonyispht.devicealert.core.RulePattern>,
    onTeach: (io.github.tonyispht.devicealert.core.RulePattern, String, String) -> Unit,
) {
    if (patterns.isEmpty()) {
        Text("No steady clue in this device's broadcast to teach from (random address and no data).", style = MaterialTheme.typography.labelSmall, color = Neon.TextDim)
        return
    }
    var chosen by rememberSaveable { mutableStateOf(0) }
    var type by rememberSaveable { mutableStateOf(identity.type.orEmpty()) }
    var model by rememberSaveable { mutableStateOf("") }
    var saved by rememberSaveable { mutableStateOf(false) }
    Text("TEACH THE APP", style = MaterialTheme.typography.labelSmall, color = Neon.Magenta)
    Text("Pick the clue that recognizes this kind of device, then say what it is. Every device that matches gets this label.", style = MaterialTheme.typography.labelSmall, color = Neon.TextDim)
    patterns.forEachIndexed { i, p ->
        androidx.compose.material3.FilterChip(selected = chosen == i, onClick = { chosen = i; saved = false }, label = { Text(p.description) })
    }
    androidx.compose.material3.OutlinedTextField(
        value = type, onValueChange = { type = it.take(40); saved = false }, singleLine = true,
        label = { Text("What is it? (for example Thermometer)") }, modifier = Modifier.fillMaxWidth(),
    )
    androidx.compose.material3.OutlinedTextField(
        value = model, onValueChange = { model = it.take(40); saved = false }, singleLine = true,
        label = { Text("Model (optional)") }, modifier = Modifier.fillMaxWidth(),
    )
    OutlinedButton(
        onClick = { onTeach(patterns[chosen.coerceIn(0, patterns.lastIndex)], type, model); saved = true },
        enabled = type.isNotBlank(), modifier = Modifier.fillMaxWidth(),
    ) { Text(if (saved) "Saved" else "Save this rule") }
}

/** A vehicle Wi-Fi network in the main list, in the same two-line style as a device: name, then tag, make and time. */
@Composable
fun VehicleNetworkRow(network: io.github.tonyispht.devicealert.core.WifiNetwork, now: Long, onClick: () -> Unit) {
    val m = network.match ?: return
    val strength = GeigerModel.strength(network.rssi.toDouble())
    val heat = heatColor(strength)
    val secondLine = androidx.compose.ui.text.buildAnnotatedString {
        withStyle(androidx.compose.ui.text.SpanStyle(color = Neon.Cyan, fontWeight = FontWeight.Bold)) { append("WI-FI") }
        append("  ")
        withStyle(androidx.compose.ui.text.SpanStyle(color = Neon.TextDim)) {
            append(io.github.tonyispht.devicealert.core.VehicleWifi.title(m) + " · " + ago(now, network.lastSeenMillis))
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .background(Neon.Panel.copy(alpha = 0.75f))
            .clickable(onClick = onClick),
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawRect(heat, size = Size(2.dp.toPx(), size.height))
        }
        Row(
            Modifier.padding(start = 6.dp, end = 2.dp, top = 2.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            io.github.tonyispht.devicealert.ui.common.TinyIcon(io.github.tonyispht.devicealert.ui.common.CategoryIcons.CAR, "Vehicle Wi-Fi")
            SignalBars(network.rssi)
            Column(Modifier.weight(1f)) {
                Text(
                    network.ssid.ifEmpty { "(hidden network)" },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 15.sp),
                    fontWeight = FontWeight.Bold,
                    color = Neon.Green,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    secondLine,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text("${network.rssi}", style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp), fontWeight = FontWeight.Bold, color = heat)
        }
        Canvas(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp)) {
            drawRect(Neon.Line.copy(alpha = 0.3f))
            drawRect(heat, size = Size(size.width * strength, size.height))
        }
    }
}

/**
 * One device on one line in small text: icon, signal, name, then type or maker, address, tags and age.
 * Everything that does not fit is cut off at the edge; the sheet (tap) has the full details.
 */
@Composable
fun SingleLineDeviceRow(
    device: NearbyDevice,
    identity: DeviceIdentity,
    customName: String?,
    tracker: Boolean,
    isNew: Boolean,
    watched: Boolean,
    mine: Boolean,
    now: Long,
    onClick: () -> Unit,
) {
    val heat = heatColor(GeigerModel.strength(device.rssi.toDouble()))
    val title = customName ?: device.name ?: identity.title ?: stringResource(R.string.nearby_device_unnamed)
    val tags = listOfNotNull(
        if (tracker) stringResource(R.string.nearby_tracker_badge) else null,
        if (isNew) stringResource(R.string.nearby_new_badge) else null,
        if (watched) stringResource(R.string.nearby_watched) else null,
        if (mine) stringResource(R.string.nearby_mine_badge) else null,
    )
    val details = listOfNotNull(
        identity.title?.takeIf { it != title },
        identity.vendor?.takeIf { it != title && it != identity.title },
        device.address,
        ago(now, device.lastSeenMillis),
    )
    val text = androidx.compose.ui.text.buildAnnotatedString {
        withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = if (customName != null) Neon.Green else if (device.name.isNullOrBlank() && identity.title != null) Neon.Cyan else Neon.Text)) { append(title) }
        if (tags.isNotEmpty()) withStyle(androidx.compose.ui.text.SpanStyle(color = if (watched) Neon.Magenta else Color(0xFFFFE600), fontWeight = FontWeight.Bold)) { append(" " + tags.joinToString(" ")) }
        withStyle(androidx.compose.ui.text.SpanStyle(color = Neon.TextDim)) { append(" · " + details.joinToString(" · ")) }
    }
    SingleLineFrame(heat = if (watched) Neon.Magenta else heat, symbol = io.github.tonyispht.devicealert.ui.common.CategoryIcons.of(DeviceCategory.of(identity.type)), rssi = device.rssi, text = text, onClick = onClick)
}

/** A vehicle Wi-Fi network on one line, matching [SingleLineDeviceRow]. */
@Composable
fun SingleLineVehicleRow(network: io.github.tonyispht.devicealert.core.WifiNetwork, now: Long, onClick: () -> Unit) {
    val m = network.match ?: return
    val text = androidx.compose.ui.text.buildAnnotatedString {
        withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = Neon.Green)) { append(network.ssid.ifEmpty { "(hidden network)" }) }
        withStyle(androidx.compose.ui.text.SpanStyle(color = Neon.Cyan, fontWeight = FontWeight.Bold)) { append(" WI-FI") }
        withStyle(androidx.compose.ui.text.SpanStyle(color = Neon.TextDim)) {
            append(" · " + listOfNotNull(io.github.tonyispht.devicealert.core.VehicleWifi.title(m), m.confidence.label, network.bssid, network.vendor, ago(now, network.lastSeenMillis)).joinToString(" · "))
        }
    }
    SingleLineFrame(heat = heatColor(GeigerModel.strength(network.rssi.toDouble())), symbol = io.github.tonyispht.devicealert.ui.common.CategoryIcons.CAR, rssi = network.rssi, text = text, onClick = onClick)
}

@Composable
private fun SingleLineFrame(heat: Color, symbol: String, rssi: Int, text: androidx.compose.ui.text.AnnotatedString, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(Neon.Panel.copy(alpha = 0.75f))
            .clickable(onClick = onClick),
    ) {
        Canvas(Modifier.matchParentSize()) { drawRect(heat, size = Size(2.dp.toPx(), size.height)) }
        Row(
            Modifier.padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            io.github.tonyispht.devicealert.ui.common.TinyIcon(symbol, "", small = true)
            Text(
                text,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text("$rssi", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), fontWeight = FontWeight.Bold, color = heat)
        }
    }
}
