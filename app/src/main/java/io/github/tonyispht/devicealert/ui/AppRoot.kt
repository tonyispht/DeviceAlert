package io.github.tonyispht.devicealert.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.LifecycleResumeEffect

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.tonyispht.devicealert.AppContainer
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.core.MatchType
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.scan.NearbyScanner
import io.github.tonyispht.devicealert.ui.history.DetectionDetailsScreen
import io.github.tonyispht.devicealert.ui.history.DetectionDetailsViewModel
import io.github.tonyispht.devicealert.ui.history.HistoryScreen
import io.github.tonyispht.devicealert.ui.history.HistoryViewModel
import io.github.tonyispht.devicealert.ui.home.HomeScreen
import io.github.tonyispht.devicealert.ui.home.HomeViewModel
import io.github.tonyispht.devicealert.ui.nearby.NearbyViewModel
import io.github.tonyispht.devicealert.ui.settings.DiagnosticsScreen
import io.github.tonyispht.devicealert.update.AutoUpdateCheck
import io.github.tonyispht.devicealert.ui.common.LocalMonitoringActive
import io.github.tonyispht.devicealert.ui.common.NeonBackdrop
import io.github.tonyispht.devicealert.ui.update.UpdateScreen
import io.github.tonyispht.devicealert.ui.update.UpdateViewModel
import io.github.tonyispht.devicealert.ui.settings.SettingsScreen
import io.github.tonyispht.devicealert.ui.settings.SettingsViewModel
import io.github.tonyispht.devicealert.ui.watchlist.FormPrefill
import io.github.tonyispht.devicealert.ui.watchlist.WatchEntryFormScreen
import io.github.tonyispht.devicealert.ui.watchlist.WatchEntryFormViewModel
import io.github.tonyispht.devicealert.ui.watchlist.WatchListScreen
import io.github.tonyispht.devicealert.ui.watchlist.WatchListViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private enum class Route { HOME, WATCH_LIST, FORM, SETTINGS, DIAGNOSTICS, HISTORY, DETAILS, UPDATES, SENSORS, COLLECTION, COLLECTION_DETAIL, VEHICLES, PROFILE, MAP }

private const val NEW_ENTRY = 0L

/** Minimal state-based navigation, so no navigation library is needed yet. */
@Composable
fun AppRoot() {
    val appContext = LocalContext.current.applicationContext
    val container = (appContext as DeviceAlertApp).container
    var route by rememberSaveable { mutableStateOf(Route.HOME) }
    var editId by rememberSaveable { mutableLongStateOf(NEW_ENTRY) }
    var prefillType by rememberSaveable { mutableStateOf("") }
    var prefillValue by rememberSaveable { mutableStateOf("") }
    var prefillLabel by rememberSaveable { mutableStateOf("") }
    var detailsId by rememberSaveable { mutableLongStateOf(0L) }
    var collectionAddress by rememberSaveable { mutableStateOf("") }
    var mapAddress by rememberSaveable { mutableStateOf("") }
    var mapBack by rememberSaveable { mutableStateOf(Route.HOME) }
    var replay by rememberSaveable { mutableStateOf(false) }
    fun openMap(address: String, from: Route) {
        replay = false
        mapAddress = address
        mapBack = from
        route = Route.MAP
    }
    // A new number for every time the form is opened. The form's ViewModel is kept per key; without this, reopening
    // Add (or editing the same entry again) reused the finished ViewModel, which was still marked "saved" and
    // closed the form again at once.
    var formOpenCount by rememberSaveable { mutableIntStateOf(0) }

    // A tap on an alert notification asks to open that stored detection.
    val requested by container.openDetectionRequests.collectAsState()
    LaunchedEffect(requested) {
        requested?.let { id ->
            detailsId = id
            route = Route.DETAILS
            container.openDetectionRequests.value = null
        }
    }

    // Locate on an alert goes to Home, which opens the Locate screen.
    val locate by container.locateRequests.collectAsState()
    LaunchedEffect(locate) { if (locate != null) route = Route.HOME }

    // Optional daily check for a new release, only when the user turned it on.
    LaunchedEffect(Unit) { AutoUpdateCheck.runIfDue(container, appContext) }

    // Player profile. Progress is counted in AppContainer; this only draws it and shows level-up messages.
    // It starts hidden so a hidden game never flashes on screen while the stored choice loads.
    val gameProfile by container.gameRepository.profile.collectAsState(
        initial = io.github.tonyispht.devicealert.core.PlayerProfile(visible = false),
    )
    val gameVisible by androidx.compose.runtime.rememberUpdatedState(gameProfile.visible)
    LaunchedEffect(Unit) { container.gameRepository.record(io.github.tonyispht.devicealert.core.GameEvent.AppOpened) }
    LaunchedEffect(Unit) {
        container.gameRepository.levelUps.collect { level ->
            if (gameVisible) {
                android.widget.Toast.makeText(
                    appContext,
                    "Level $level: " + io.github.tonyispht.devicealert.core.GameEngine.title(level),
                    android.widget.Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    // Home keeps its own screen state while the map is open.
    val savedScreens = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    BackHandler(enabled = route != Route.HOME) {
        route = when (route) {
            Route.FORM -> Route.WATCH_LIST
            Route.DIAGNOSTICS -> Route.SETTINGS
            Route.DETAILS -> Route.HISTORY
            Route.UPDATES -> Route.SETTINGS
            Route.COLLECTION_DETAIL -> Route.COLLECTION
            Route.MAP -> mapBack
            else -> Route.HOME
        }
    }

    val nearbyVm = viewModel<NearbyViewModel>(factory = viewModelFactory {
        initializer {
            NearbyViewModel(
                NearbyScanner(
                    context = appContext,
                    scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
                    rateLimiter = container.scanRateLimiter,
                    clock = MonotonicClock,
                ),
                container.watchListRepository,
                container.deviceIdentifier,
                container.deviceNameRepository,
                container.seenDeviceRepository,
                container.ignoredDeviceRepository,
                container.settingsRepository,
                { address -> io.github.tonyispht.devicealert.scan.GattReader(appContext).readIdentity(address) },
                container.resolvedNameRepository,
                container.sensorRepository,
                { detection -> container.alertCoordinator.onDetection(detection) },
                container.userRuleRepository,
                container.collectionCollector,
                container.hiddenDeviceRepository,
            )
        }
    })
    androidx.compose.runtime.SideEffect {
        nearbyVm.clusterSink = { list ->
            list.forEach { d ->
                container.clusterController.offerBluetooth(d.address, d.name, d.rssi, d.manufacturerHex, d.serviceUuids, d.lastSeenMillis)
                container.guardController.offer(d.address, d.name, d.rssi, d.manufacturerHex, d.serviceUuids, d.lastSeenMillis)
                // The list holds devices for a while after they go quiet; only note a position for one heard just now.
                if (MonotonicClock.nowMillis() - d.lastSeenMillis < 5_000L) {
                    container.spotLogger.offer(d.address, d.name, d.rssi)
                    container.followController.offer(d.address, d.name, d.rssi, d.manufacturerHex, d.serviceUuids)
                }
            }
        }
        nearbyVm.gameSink = { a -> container.appScope.launch { container.gameRepository.record(io.github.tonyispht.devicealert.core.GameEvent.Action(a)) } }
    }

    // The scan runs while the app is on screen, whichever page is open, so the map, the sounds and the lists keep up.
    LifecycleResumeEffect(nearbyVm) {
        container.appScanning = { nearbyVm.status.value == io.github.tonyispht.devicealert.scan.NearbyStatus.SCANNING }
        nearbyVm.onResume()
        onPauseOrDispose { nearbyVm.stop() }
    }

    // One vehicle Wi-Fi scanner shared by Home (car rows in the main list) and the Cars screen.
    val vehiclesVm = viewModel<io.github.tonyispht.devicealert.ui.vehicles.VehiclesViewModel>(factory = viewModelFactory {
        initializer {
            io.github.tonyispht.devicealert.ui.vehicles.VehiclesViewModel(
                io.github.tonyispht.devicealert.scan.WifiScanner(appContext, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)),
                MonotonicClock,
                { bssid -> container.deviceIdentifier.vendorOf(bssid) },
                { list -> list.forEach { container.logVehicle(it) } },
            )
        }
    })

    // Short sound for each new device found, when switched on in Settings.
    val soundSettings by androidx.compose.runtime.rememberUpdatedState(
        container.settingsRepository.settings.collectAsState(initial = io.github.tonyispht.devicealert.core.AppSettings()).value,
    )
    LaunchedEffect(nearbyVm) {
        nearbyVm.newDeviceEvents.collect {
            val st = soundSettings
            if (st.newDeviceSound && st.soundEnabled) {
                io.github.tonyispht.devicealert.alert.NewDeviceSound.get(appContext).play(io.github.tonyispht.devicealert.core.NewDeviceSoundKind.parse(st.newDeviceSoundKind))
            }
        }
    }
    val live by container.monitoringState.snapshot.collectAsState()
    androidx.compose.runtime.CompositionLocalProvider(LocalMonitoringActive provides live.serviceRunning) {
    NeonBackdrop {
    when (route) {
        Route.HOME -> savedScreens.SaveableStateProvider("home") {
            val vm = viewModel<HomeViewModel>(factory = viewModelFactory {
                initializer { HomeViewModel(container, appContext) }
            })
            HomeScreen(
                viewModel = vm,
                onOpenWatchList = { route = Route.WATCH_LIST },
                nearby = nearbyVm,
                vehicles = vehiclesVm,
                onPickDevice = { type, value, label ->
                    editId = NEW_ENTRY
                    prefillType = type.name
                    prefillValue = value
                    prefillLabel = label
                    formOpenCount++
                    route = Route.FORM
                },
                onOpenHistory = { route = Route.HISTORY },
                onOpenSettings = { route = Route.SETTINGS },
                onOpenUpdates = { route = Route.UPDATES },
                onOpenSensors = { route = Route.SENSORS },
                onOpenCollection = { route = Route.COLLECTION },
                onOpenVehicles = { route = Route.VEHICLES },
                onOpenMap = { openMap("", Route.HOME) },
                onReplay = { openMap(it, Route.HOME); replay = true },
                showPlayerCard = gameProfile.visible,
                playerCard = {
                    io.github.tonyispht.devicealert.ui.profile.PlayerCard(gameProfile, onClick = { route = Route.PROFILE })
                },
            )
        }
        Route.COLLECTION -> {
            val vm = viewModel<io.github.tonyispht.devicealert.ui.collection.CollectionViewModel>(factory = viewModelFactory {
                initializer {
                    io.github.tonyispht.devicealert.ui.collection.CollectionViewModel(container.seenDeviceRepository, container.deviceNameRepository, container.deviceIdentifier)
                }
            })
            io.github.tonyispht.devicealert.ui.collection.CollectionScreen(
                viewModel = vm,
                nearby = nearbyVm,
                onBack = { route = Route.HOME },
                onOpenDetail = { address -> collectionAddress = address; route = Route.COLLECTION_DETAIL },
                onPickDevice = { type, value, label ->
                    editId = NEW_ENTRY
                    prefillType = type.name
                    prefillValue = value
                    prefillLabel = label
                    formOpenCount++
                    route = Route.FORM
                },
            )
        }
        Route.COLLECTION_DETAIL -> {
            val address = collectionAddress
            val vm = viewModel<io.github.tonyispht.devicealert.ui.collection.CollectionDetailViewModel>(
                key = "collection-$address",
                factory = viewModelFactory {
                    initializer {
                        io.github.tonyispht.devicealert.ui.collection.CollectionDetailViewModel(container.seenDeviceRepository, container.deviceNameRepository, address)
                    }
                },
            )
            io.github.tonyispht.devicealert.ui.collection.CollectionDetailScreen(viewModel = vm, onBack = { route = Route.COLLECTION }, onShowMap = { openMap(address, Route.COLLECTION_DETAIL) })
        }
        Route.VEHICLES -> {
            io.github.tonyispht.devicealert.ui.vehicles.VehiclesScreen(
                viewModel = vehiclesVm,
                onBack = { route = Route.HOME },
                onWatch = { bssid, label ->
                    editId = NEW_ENTRY
                    prefillType = MatchType.MAC.name
                    prefillValue = bssid
                    prefillLabel = label
                    formOpenCount++
                    route = Route.FORM
                },
            )
        }
        Route.SENSORS -> {
            val vm = viewModel<io.github.tonyispht.devicealert.ui.sensors.SensorsViewModel>(factory = viewModelFactory {
                initializer { io.github.tonyispht.devicealert.ui.sensors.SensorsViewModel(container.sensorRepository, container.deviceNameRepository, container.resolvedNameRepository) }
            })
            io.github.tonyispht.devicealert.ui.sensors.SensorsScreen(viewModel = vm, onBack = { route = Route.HOME })
        }
        Route.WATCH_LIST -> {
            val vm = viewModel<WatchListViewModel>(factory = viewModelFactory {
                initializer { WatchListViewModel(container.watchListRepository, container.deviceNameRepository, container.ignoredDeviceRepository, container.resolvedNameRepository, container.sensorRepository, container.seenDeviceRepository, container.hiddenDeviceRepository, container::backupExtras, container::restoreExtras, container::canOpenSound) }
            })
            WatchListScreen(
                viewModel = vm,
                onBack = { route = Route.HOME },
                onAdd = { editId = NEW_ENTRY; prefillType = ""; prefillValue = ""; prefillLabel = ""; formOpenCount++; route = Route.FORM },
                onEdit = { id -> editId = id; prefillType = ""; prefillValue = ""; prefillLabel = ""; formOpenCount++; route = Route.FORM },
            )
        }
        Route.FORM -> {
            val id = editId
            val prefill = if (prefillType.isNotEmpty()) {
                FormPrefill(MatchType.valueOf(prefillType), prefillValue, prefillLabel)
            } else null
            val vm = viewModel<WatchEntryFormViewModel>(
                key = "form-$formOpenCount-$id-$prefillType-$prefillValue",
                factory = viewModelFactory {
                    initializer {
                        WatchEntryFormViewModel(container.watchListRepository, id.takeIf { it != NEW_ENTRY }, prefill)
                    }
                },
            )
            WatchEntryFormScreen(
                viewModel = vm,
                isEdit = id != NEW_ENTRY,
                onClose = { route = Route.WATCH_LIST },
            )
        }
        Route.SETTINGS -> {
            val vm = viewModel<SettingsViewModel>(factory = viewModelFactory {
                initializer { SettingsViewModel(container.settingsRepository, container.alertCoordinator, container.ignoredDeviceRepository, container.resolvedNameRepository, container.userRuleRepository, container.rulesUpdater, container.seenDeviceRepository, container.collectionCollector, container.hiddenDeviceRepository) }
            })
            SettingsScreen(
                viewModel = vm,
                onBack = { route = Route.HOME },
                onOpenDiagnostics = { route = Route.DIAGNOSTICS },
                onOpenUpdates = { route = Route.UPDATES },
                databaseInfo = container.deviceIdentifier.meta,
                gameSection = {
                    io.github.tonyispht.devicealert.ui.profile.GameSettingsSection(
                        profile = gameProfile,
                        onVisibleChange = container.gameRepository::setVisible,
                        onOpenProfile = { route = Route.PROFILE },
                    )
                },
            )
        }
        Route.HISTORY -> {
            val vm = viewModel<HistoryViewModel>(factory = viewModelFactory {
                initializer { HistoryViewModel(container.historyRepository) }
            })
            HistoryScreen(viewModel = vm, onBack = { route = Route.HOME }, onOpen = { id -> detailsId = id; route = Route.DETAILS })
        }
        Route.DETAILS -> {
            val id = detailsId
            val vm = viewModel<DetectionDetailsViewModel>(
                key = "details-$id",
                factory = viewModelFactory { initializer { DetectionDetailsViewModel(container.historyRepository, id) } },
            )
            DetectionDetailsScreen(
                viewModel = vm,
                onBack = { route = Route.HISTORY },
                onAction = { row, action ->
                    if (action == io.github.tonyispht.devicealert.core.AlertAction.LOCATE) {
                        container.alertCoordinator.silence()
                        container.locateRequests.value = row.keyList().first { io.github.tonyispht.devicealert.core.MacAddress.normalize(it) != null }
                    } else {
                        container.mainScope.launch { vm.message = io.github.tonyispht.devicealert.alert.AlertActions.perform(container, row, action) }
                    }
                },
                onShowMap = { openMap(it, Route.DETAILS) },
                onSnooze = { row -> container.alertCoordinator.snooze(row.address) { vm.message = "Snoozed." } },
            )
        }
        Route.UPDATES -> {
            val vm = viewModel<UpdateViewModel>(factory = viewModelFactory {
                initializer { UpdateViewModel(container, appContext) }
            })
            UpdateScreen(viewModel = vm, message = container.updateMessage, onBack = { route = Route.SETTINGS })
        }
        Route.MAP -> io.github.tonyispht.devicealert.ui.map.MapScreen(
            address = mapAddress.ifEmpty { null },
            onDevice = { mapAddress = it.orEmpty(); replay = false },
            onClose = { route = mapBack; replay = false },
            startReplay = replay,
        )
        Route.PROFILE -> io.github.tonyispht.devicealert.ui.profile.ProfileScreen(
            profile = gameProfile,
            onBack = { route = Route.HOME },
            onRename = container.gameRepository::setName,
            onHide = {
                container.gameRepository.setVisible(false)
                route = Route.HOME
            },
            onReset = container.gameRepository::reset,
        )
        Route.DIAGNOSTICS -> DiagnosticsScreen(
            state = container.monitoringState,
            eventLog = container.eventLog,
            watchList = container.watchListRepository,
            settingsRepository = container.settingsRepository,
            onBack = { route = Route.SETTINGS },
        )
    }
    }
    }
}
