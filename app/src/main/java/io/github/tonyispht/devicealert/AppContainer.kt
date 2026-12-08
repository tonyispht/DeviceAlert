package io.github.tonyispht.devicealert

import android.content.Context
import io.github.tonyispht.devicealert.alert.AlertCoordinator
import io.github.tonyispht.devicealert.alert.AlertNotifications
import io.github.tonyispht.devicealert.alert.AlertPlayer
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.core.ScanRateLimiter
import io.github.tonyispht.devicealert.core.SnoozeBook
import io.github.tonyispht.devicealert.data.AppDatabase
import io.github.tonyispht.devicealert.data.EventLogStore
import io.github.tonyispht.devicealert.data.HistoryRepository
import io.github.tonyispht.devicealert.data.SettingsRepository
import io.github.tonyispht.devicealert.data.WatchListRepository
import io.github.tonyispht.devicealert.service.MonitoringState
import io.github.tonyispht.devicealert.update.UpdateInfo
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentifier
import io.github.tonyispht.devicealert.data.DeviceDbLoader
import io.github.tonyispht.devicealert.data.DeviceNameRepository
import io.github.tonyispht.devicealert.data.IgnoredDeviceRepository
import io.github.tonyispht.devicealert.data.SeenDeviceRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

/** Manual dependency injection: one place that builds long-lived objects. */
class AppContainer(context: Context) {
    private val appContext: Context = context.applicationContext
    private val database: AppDatabase = AppDatabase.create(context)

    /** For background work that must outlive a screen or the service, such as persisting a setting. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Main-thread scope for audio and notifications. */
    val mainScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val spotDao = database.spotDao()
    val watchListRepository: WatchListRepository = WatchListRepository(database.watchEntryDao())
    val historyRepository: HistoryRepository = HistoryRepository(database.detectionDao())
    val settingsRepository: SettingsRepository = SettingsRepository(context)
    val deviceNameRepository: DeviceNameRepository = DeviceNameRepository(context)
    val ignoredDeviceRepository: IgnoredDeviceRepository = IgnoredDeviceRepository(context)
    val hiddenDeviceRepository = io.github.tonyispht.devicealert.data.HiddenDeviceRepository(context)
    val seenDeviceRepository: SeenDeviceRepository = SeenDeviceRepository(database.seenDeviceDao())
    val resolvedNameRepository = io.github.tonyispht.devicealert.data.ResolvedNameRepository(database.resolvedNameDao())
    val sensorRepository = io.github.tonyispht.devicealert.data.SensorRepository(database.sensorDao())
    val userRuleRepository = io.github.tonyispht.devicealert.data.UserRuleRepository(context)
    val gameRepository = io.github.tonyispht.devicealert.data.GameRepository(context, appScope)
    val monitoringState: MonitoringState = MonitoringState()

    /** Recent signal readings and packets for every device the Scan nearby screen hears. Memory only. */
    val signalLog = io.github.tonyispht.devicealert.core.signal.SignalLog()
    val trendBook = io.github.tonyispht.devicealert.core.signal.TrendBook()

    /** Bundled vendor and device-type database. Loaded on first use; the first call is started in the background. */
    val deviceIdentifier: DeviceIdentifier by lazy { DeviceDbLoader.load(context) }

    val rulesUpdater: io.github.tonyispht.devicealert.update.RulesUpdater by lazy {
        io.github.tonyispht.devicealert.update.RulesUpdater(context, deviceIdentifier)
    }

    /** Feeds the device collection from the Home scan and the monitoring service. Batched, on the phone only. */
    val collectionCollector = io.github.tonyispht.devicealert.data.CollectionCollector(seenDeviceRepository, { deviceIdentifier }, appScope)

    init {
        appScope.launch { runCatching { collectionCollector.setReadModels(resolvedNameRepository.loadModels()) } }
        // When the device rules change (taught or downloaded), work the type of collected devices out again.
        appScope.launch {
            runCatching {
                deviceIdentifier.revision.drop(1).collectLatest {
                    delay(3_000) // a new value cancels this wait, so a burst of rule changes works once
                    runCatching { collectionCollector.reidentifyAll() }
                }
            }
        }
        appScope.launch { resolvedNameRepository.cleared.collect { collectionCollector.clearReads() } }
        // Retention: the limits from Settings apply to the collection, and a lower limit trims it at once.
        appScope.launch {
            settingsRepository.settings.map { it.collectionCap to it.collectionMaxAgeDays }.distinctUntilChanged().collect { (cap, days) ->
                seenDeviceRepository.cap = cap
                seenDeviceRepository.maxAgeMillis = if (days > 0) days * 86_400_000L else null
                runCatching { seenDeviceRepository.prune(System.currentTimeMillis()) }
            }
        }
        // Files left from sharing a backup or CSV are removed when the app starts.
        appScope.launch(Dispatchers.IO) { runCatching { io.github.tonyispht.devicealert.ui.common.ShareFile.clean(context) } }
        appScope.launch { runCatching { deviceIdentifier } }
        // Rules the user taught the app feed the identifier, and every screen that shows a title refreshes.
        appScope.launch {
            userRuleRepository.rules.collect { rules ->
                runCatching { deviceIdentifier.setUserRules(rules.map { it.toFingerprint() }) }
            }
        }
        // Player profile: progress is counted here, not in a screen, so it works with the app closed and the game hidden.
        io.github.tonyispht.devicealert.data.GameTracker(
            game = gameRepository,
            scope = appScope,
            history = historyRepository.entries,
            newDevices = collectionCollector.newDevices,
            seen = seenDeviceRepository,
            monitoring = monitoringState.snapshot.map { it.serviceRunning },
        ).start()
    }
    val eventLog: EventLogStore = EventLogStore(context)

    /** Scans through a USB Bluetooth adapter when one is plugged in and the Settings switch is on. */
    val externalAdapter = io.github.tonyispht.devicealert.scan.ExternalAdapter(context, appScope, settingsRepository.settings) { eventLog.add(it) }

    /** The single limiter every BLE scan start (monitoring and Scan nearby) must go through. */
    val scanRateLimiter: ScanRateLimiter = ScanRateLimiter(MonotonicClock)

    private val snoozePrefs = context.applicationContext.getSharedPreferences("snooze", Context.MODE_PRIVATE)

    /** Wall-clock time and stored, so a snooze survives Android restarting the app or the phone. */
    val snoozeBook: SnoozeBook = SnoozeBook(
        clock = { System.currentTimeMillis() },
        initial = snoozePrefs.getStringSet("until", emptySet()).orEmpty().mapNotNull { line ->
            val p = line.split("\t")
            p.getOrNull(1)?.toLongOrNull()?.let { p[0] to it }
        }.toMap(),
        onChange = { map -> snoozePrefs.edit().putStringSet("until", map.mapTo(HashSet()) { "${it.key}\t${it.value}" }).apply() },
    )
    val alertPlayer: AlertPlayer = AlertPlayer(context, mainScope)
    val alertCoordinator: AlertCoordinator = AlertCoordinator(
        context = context,
        scope = mainScope,
        history = historyRepository,
        settings = settingsRepository,
        player = alertPlayer,
        notifications = AlertNotifications(context),
        snoozes = snoozeBook,
        state = monitoringState,
    )

    /** Learns what is normally around, then flags newcomers, trackers and followers. See the Guard screen. */
    val guardController = io.github.tonyispht.devicealert.core.guard.GuardController(
        context = context,
        scope = mainScope,
        clock = MonotonicClock,
        identifier = { deviceIdentifier },
        mine = ignoredDeviceRepository.ignored,
        hidden = hiddenDeviceRepository.hidden,
        names = deviceNameRepository.names,
        trackerAlerts = settingsRepository.settings.map { it.trackerAlerts },
        raise = { alertCoordinator.onDetection(it) },
        onAlert = { appScope.launch { gameRepository.record(io.github.tonyispht.devicealert.core.GameEvent.Action(io.github.tonyispht.devicealert.core.GameAction.GUARD_ALERT)) } },
    )

    /** Works out what the mix of devices nearby suggests, such as a shop or a hacking kit. See the Clusters screen. */
    val clusterController = io.github.tonyispht.devicealert.core.cluster.ClusterController(
        context = context,
        scope = mainScope,
        clock = MonotonicClock,
        identifier = { deviceIdentifier },
        mine = ignoredDeviceRepository.ignored,
        hidden = hiddenDeviceRepository.hidden,
        hideRules = hiddenDeviceRepository.rules,
        vehicleWifiOn = settingsRepository.settings.map { it.vehicleWifi },
        raise = { alertCoordinator.onDetection(it) },
        record = { alertCoordinator.record(it) },
    )

    /** Notes where devices are heard, for the map, while that switch is on. */
    val spotLogger = io.github.tonyispht.devicealert.location.SpotLogger(
        context, mainScope, spotDao, settingsRepository.settings.map { it.locationLog }, MonotonicClock,
    )

    /** Follower memory for the Safety screen: what has been near, across restarts and days. */
    val followController = io.github.tonyispht.devicealert.core.follow.FollowController(
        context = context,
        scope = mainScope,
        identifier = { deviceIdentifier },
        mine = ignoredDeviceRepository.ignored,
        hidden = hiddenDeviceRepository.hidden,
        names = deviceNameRepository.names,
        wanted = settingsRepository.settings.map { it.followMemory },
        position = { spotLogger.position() },
        place = { guardController.placeFix?.takeIf { it.saved }?.name },
    )

    val appLock = io.github.tonyispht.devicealert.lock.AppLock(context)

    /** Whether the app's own screen is scanning right now, and so handles the new-device sound itself. */
    @Volatile var appScanning: () -> Boolean = { false }

    init {
        appScope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                val days = settingsRepository.settings.first().collectionMaxAgeDays
                if (days > 0) spotDao.deleteOlderThan(now - days * 86_400_000L)
                spotDao.deleteOrphans(now - 86_400_000L)
            }
        }
    }

    /** Records a vehicle Wi-Fi network in the collection, from the Cars scan or the monitoring service. */
    fun logVehicle(network: io.github.tonyispht.devicealert.core.WifiNetwork) {
        val m = network.match ?: return
        if (MonotonicClock.nowMillis() - network.lastSeenMillis < 10_000L) {
            mainScope.launch { spotLogger.offer(network.bssid, network.ssid.ifEmpty { null }, network.rssi) }
        }
        collectionCollector.onAdvert(
            network.bssid, network.ssid.ifEmpty { null }, network.rssi, emptyMap(), emptyList(),
            typeOverride = io.github.tonyispht.devicealert.core.VehicleWifi.COLLECTION_TYPE,
            titleOverride = io.github.tonyispht.devicealert.core.VehicleWifi.title(m),
        )
    }

    /** Set when a notification asks to open a stored detection; the UI navigates and clears it. */
    val openDetectionRequests: MutableStateFlow<Long?> = MutableStateFlow(null)

    /** Set when an alert asks to Locate an address; Home opens Locate and clears it. */
    val locateRequests: MutableStateFlow<String?> = MutableStateFlow(null)

    /** Settings, guard places and cluster choices for the backup file. */
    suspend fun backupExtras(): io.github.tonyispht.devicealert.core.BackupExtras {
        val settings = io.github.tonyispht.devicealert.core.SettingsBackup.toMap(settingsRepository.settings.first())
        return kotlinx.coroutines.withContext(Dispatchers.Main) {
            val (enabled, config, places) = guardController.backup()
            io.github.tonyispht.devicealert.core.BackupExtras(settings, enabled, config, places, clusterController.backup())
        }
    }

    suspend fun restoreExtras(extras: io.github.tonyispht.devicealert.core.BackupExtras) {
        if (extras.settings.isNotEmpty()) {
            val current = settingsRepository.settings.first()
            // A custom sound is only a pointer to a file on the phone: keep it only if the app can still open it.
            val map = extras.settings.filterNot { it.key == "soundUri" && !canOpenSound(it.value) }
            settingsRepository.restore(io.github.tonyispht.devicealert.core.SettingsBackup.apply(current, map))
        }
        kotlinx.coroutines.withContext(Dispatchers.Main) {
            if (extras.guardEnabled != null || extras.places.isNotEmpty()) guardController.restore(extras.guardEnabled, extras.guardConfig, extras.places)
            if (extras.clusters.isNotEmpty()) clusterController.restore(extras.clusters)
        }
    }

    fun canOpenSound(uri: String): Boolean = runCatching {
        appContext.contentResolver.openAssetFileDescriptor(android.net.Uri.parse(uri), "r")?.use { true } ?: false
    }.getOrDefault(false)

    /** A newer release found by an update check, shown on Home and on the Updates screen. */
    val availableUpdate: MutableStateFlow<UpdateInfo?> = MutableStateFlow(null)

    /** Message from the Android installer (waiting for confirmation, or why an install failed). */
    val updateMessage: MutableStateFlow<String?> = MutableStateFlow(null)
}
