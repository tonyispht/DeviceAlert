package io.github.tonyispht.devicealert.service

import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.location.LocationManager
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.tonyispht.devicealert.DeviceAlertApp
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.AppSettings
import io.github.tonyispht.devicealert.core.ClassicDiscoveryPlan
import io.github.tonyispht.devicealert.core.Detection
import io.github.tonyispht.devicealert.core.DetectionProcessor
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.core.PresenceTracker
import io.github.tonyispht.devicealert.core.ScanPlanner
import io.github.tonyispht.devicealert.core.WatchEntry
import io.github.tonyispht.devicealert.scan.BleScanController
import io.github.tonyispht.devicealert.scan.ClassicDiscovery
import io.github.tonyispht.devicealert.scan.ScanSupport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service (type connectedDevice) that keeps the BLE scan alive with the app closed or the screen
 * off. It restores itself after the system restarts it (START_STICKY, state read from storage) and never
 * needs the UI. Everything runs on the main thread.
 */
class MonitoringService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var container: io.github.tonyispht.devicealert.AppContainer
    private lateinit var notifications: ServiceNotifications
    private lateinit var controller: BleScanController
    private lateinit var tracker: PresenceTracker
    private lateinit var processor: DetectionProcessor
    private lateinit var classic: ClassicDiscovery
    private val trackerWatch = io.github.tonyispht.devicealert.core.TrackerWatch()
    private var ignored = io.github.tonyispht.devicealert.core.IgnoredDevices()
    private var hidden = io.github.tonyispht.devicealert.core.IgnoredDevices()
    private var hideRules = io.github.tonyispht.devicealert.core.HideRules()
    /** Addresses already heard by this service run, so each device makes the new-device sound once. */
    private val heardAddresses = HashSet<String>()

    private val screenOn = MutableStateFlow(true)

    // Vehicle Wi-Fi while monitoring: watched cars (watch-list entries by address) alert, vehicle networks are
    // collected. Only while the Settings switch is on.
    private lateinit var wifiScanner: io.github.tonyispht.devicealert.scan.WifiScanner
    private lateinit var wifiBook: io.github.tonyispht.devicealert.core.WifiNetworkBook
    private val wifiTracker = PresenceTracker(MonotonicClock)
    private val wifiProcessor = DetectionProcessor(wifiTracker, MonotonicClock)
    private var wifiRunning = false
    private var settings = AppSettings()
    private var started = false
    private var guardOn = false
    private var locationType = false
    private var locationWanted = false
    private var receiversRegistered = false
    private var lastLoggedStatus: ScannerStatus? = null
    private var lastLoggedError: String? = null

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> screenOn.value = true
                Intent.ACTION_SCREEN_OFF -> screenOn.value = false
                else -> controller.onEnvironmentChanged() // Bluetooth or location state changed
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        container = (application as DeviceAlertApp).container
        notifications = ServiceNotifications(this)
        notifications.ensureChannels()
        tracker = PresenceTracker(MonotonicClock)
        processor = DetectionProcessor(tracker, MonotonicClock) { o ->
            container.deviceIdentifier.identify(
                io.github.tonyispht.devicealert.core.devicedb.AdvertisementInfo(o.address, o.scanRecordName ?: o.cachedName, o.manufacturerHex, o.serviceUuids),
            )
        }
        wifiScanner = io.github.tonyispht.devicealert.scan.WifiScanner(this, scope)
        wifiBook = io.github.tonyispht.devicealert.core.WifiNetworkBook(MonotonicClock, { container.deviceIdentifier.vendorOf(it) })
        classic = ClassicDiscovery(
            context = this,
            scope = scope,
            onObservation = ::onObservation,
            log = { container.eventLog.add(it) },
        )
        controller = BleScanController(
            context = this,
            scope = scope,
            rateLimiter = container.scanRateLimiter,
            monoClock = MonotonicClock,
            state = container.monitoringState,
            onObservation = ::onObservation,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopMonitoring()
            return START_NOT_STICKY
        }
        // intent == null means the system restarted us after the process was killed.
        if (!started) container.eventLog.add(if (intent == null) "service restarted by system" else "service start requested")
        if (!enterForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            scope.launch { begin(restoredBySystem = intent == null) }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        container.eventLog.add("service destroyed")
        container.collectionCollector.flushSoon()
        unregisterReceivers()
        classic.shutdown()
        controller.shutdown()
        container.externalAdapter.release(io.github.tonyispht.devicealert.scan.ExternalAdapter.OWNER_SERVICE)
        wifiScanner.stop()
        container.monitoringState.update {
            it.copy(serviceRunning = false, scanner = ScannerStatus.STOPPED, devices = emptyList())
        }
        scope.cancel()
        super.onDestroy()
    }

    /** Must be called within a few seconds of startForegroundService. Returns false if it was not possible. */
    private fun enterForeground(): Boolean {
        val snapshot = container.monitoringState.snapshot.value
        return try {
            ServiceCompat.startForeground(
                this,
                ServiceNotifications.ID_MONITORING,
                notifications.buildMonitoring(snapshot.copy(serviceRunning = true)),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
            container.monitoringState.update { it.copy(serviceRunning = true) }
            // That call dropped the location type; put it back. Also a retry if it was refused earlier.
            locationType = false
            updateForegroundType(locationWanted)
            true
        } catch (e: Exception) {
            // SecurityException (permission revoked) or ForegroundServiceStartNotAllowedException (system restart
            // in the background). Do not crash; tell the user how to resume.
            val reason = e.javaClass.simpleName
            container.monitoringState.update { it.copy(serviceRunning = false, lastError = "Could not enter foreground: $reason") }
            container.eventLog.add("could not enter foreground: $reason")
            notifications.postProblem(getString(R.string.notification_problem_restart))
            false
        }
    }

    @OptIn(FlowPreview::class)
    private suspend fun begin(restoredBySystem: Boolean) {
        settings = container.settingsRepository.settings.first()
        if (restoredBySystem && !settings.monitoringDesired) {
            stopMonitoring()
            return
        }
        notifications.clearProblem()
        container.eventLog.add("settings in use: scan mode ${settings.scanMode}, classic ${settings.classicDiscovery}, gone ${settings.goneSeconds}s")
        tracker.goneMillis = settings.goneSeconds * 1000L
        screenOn.value = getSystemService(PowerManager::class.java).isInteractive
        registerReceivers()
        controller.start()
        // An external USB adapter hears every advertisement, with the screen on or off; its packets go the same way.
        container.externalAdapter.acquire(io.github.tonyispht.devicealert.scan.ExternalAdapter.OWNER_SERVICE)
        scope.launch { container.externalAdapter.packets.collect { onObservation(it.toObservation()) } }
        scope.launch { container.ignoredDeviceRepository.ignored.collect { ignored = it; processor.mine = it } }
        scope.launch { container.hiddenDeviceRepository.hidden.collect { hidden = it } }
        scope.launch { container.hiddenDeviceRepository.rules.collect { hideRules = it } }

        // Debounce so rapid watch list edits do not cause a burst of scan restarts.
        scope.launch {
            combine(
                container.watchListRepository.entries,
                container.settingsRepository.settings,
                screenOn,
                container.guardController.state.map { it.enabled }.distinctUntilChanged(),
            ) { entries, newSettings, screen, guard ->
                guardOn = guard
                Triple(entries, newSettings, screen)
            }
                .debounce(EDIT_DEBOUNCE_MILLIS)
                .collect { (entries, newSettings, screen) -> applyConfiguration(entries, newSettings, screen) }
        }
        scope.launch {
            while (isActive) {
                publish()
                delay(PUBLISH_PERIOD_MILLIS)
            }
        }
    }

    private fun applyConfiguration(storedEntries: List<WatchEntry>, newSettings: AppSettings, screen: Boolean) {
        val entries = storedEntries + io.github.tonyispht.devicealert.core.CategoryWatch.entries(newSettings.watchedCategories)
        settings = newSettings
        tracker.goneMillis = newSettings.goneSeconds * 1000L
        processor.setEntries(entries)
        // Background Wi-Fi results can be 30 minutes apart, so a car counts as gone only after a longer gap;
        // otherwise a car parked nearby would alert again after every scan.
        wifiTracker.goneMillis = maxOf(newSettings.goneSeconds * 1000L, WIFI_GONE_MILLIS)
        // A car is watched by its network's address; other kinds of entry are for Bluetooth only.
        wifiProcessor.setEntries(storedEntries.filter { it.enabled && it.matchType == io.github.tonyispht.devicealert.core.MatchType.MAC })
        updateWifi(newSettings.vehicleWifi)
        updateForegroundType(newSettings.locationLog)
        container.monitoringState.update { it.copy(enabledEntryCount = entries.count { e -> e.enabled }) }
        controller.setPlan(
            ScanPlanner.plan(
                entries, screen, newSettings.trackerAlerts, newSettings.trackerScreenOff,
                newDeviceSound = newSettings.newDeviceSound && newSettings.soundEnabled,
                guard = guardOn,
                recording = newSettings.locationLog,
            ),
            newSettings.scanMode, screen,
        )
        classic.update(
            shouldRun = ClassicDiscoveryPlan.shouldRun(newSettings.classicDiscovery, entries.count { it.enabled }),
            isScreenOn = screen,
        )
        publish()
    }

    /** Recording positions in the background needs the service to say it uses location. */
    private fun updateForegroundType(location: Boolean) {
        locationWanted = location
        if (location == locationType) return
        val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
            (if (location) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0)
        try {
            ServiceCompat.startForeground(this, ServiceNotifications.ID_MONITORING, notifications.buildMonitoring(container.monitoringState.snapshot.value), type)
            locationType = location
        } catch (e: Exception) {
            // Refused after a restart in the background without "Allow all the time" location. Scanning carries on.
            container.eventLog.add("location while closed not allowed: ${e.javaClass.simpleName}")
        }
    }

    private fun updateWifi(wanted: Boolean) {
        if (wanted == wifiRunning) return
        wifiRunning = wanted
        if (!wanted) {
            wifiScanner.stop()
            container.eventLog.add("vehicle wi-fi: off")
            return
        }
        container.eventLog.add("vehicle wi-fi: on" + (wifiScanner.problem()?.let { " (blocked: $it)" } ?: ""))
        // With the screen on the app's own screens ask for scans; the service only asks with the screen off,
        // so the two do not use up Android's scan allowance together. Results of any scan arrive here either way.
        wifiScanner.start(
            intervalMillis = io.github.tonyispht.devicealert.scan.WifiScanner.BACKGROUND_INTERVAL_MILLIS,
            shouldRequestScan = { !screenOn.value },
        ) { sightings -> onWifi(sightings) }
    }

    private fun onWifi(sightings: List<io.github.tonyispht.devicealert.core.WifiSighting>) {
        val list = wifiBook.update(sightings)
        // Old cached results would be pinned to wherever the phone is now.
        val cars = list.filter { it.match != null }.mapTo(HashSet()) { it.bssid.uppercase() }
        for (s in sightings) {
            if (s.ageMillis < 10_000L && s.bssid.uppercase() in cars) container.spotLogger.offer(s.bssid, s.ssid.ifEmpty { null }, s.rssi)
        }
        val heard = sightings.mapTo(HashSet()) { it.bssid.uppercase() }
        list.filter { it.match != null && it.bssid in heard }.forEach { container.logVehicle(it) }
        for (s in sightings) {
            val detection = wifiProcessor.process(
                io.github.tonyispht.devicealert.core.Observation(s.bssid, s.ssid.ifEmpty { null }, null, s.rssi),
            ) ?: continue
            onDetection(detection.copy(kind = io.github.tonyispht.devicealert.core.AlertKind.WIFI))
        }
    }

    private fun onObservation(observation: io.github.tonyispht.devicealert.core.Observation) {
        container.collectionCollector.onAdvert(
            observation.address, observation.scanRecordName ?: observation.cachedName, observation.rssi,
            observation.manufacturerHex, observation.serviceUuids,
        )
        container.clusterController.offerBluetooth(
            observation.address, observation.scanRecordName ?: observation.cachedName, observation.rssi,
            observation.manufacturerHex, observation.serviceUuids,
        )
        container.guardController.offer(
            observation.address, observation.scanRecordName ?: observation.cachedName, observation.rssi,
            observation.manufacturerHex, observation.serviceUuids,
        )
        container.spotLogger.offer(observation.address, observation.scanRecordName ?: observation.cachedName, observation.rssi)
        container.followController.offer(
            observation.address, observation.scanRecordName ?: observation.cachedName, observation.rssi,
            observation.manufacturerHex, observation.serviceUuids,
        )
        if (settings.trackerAlerts) checkTracker(observation)
        playNewDeviceSound(observation)
        val detection = processor.process(observation) ?: return
        onDetection(detection)
    }

    /**
     * The new-device sound while the app is not on screen (it plays the sound itself while it is scanning). Each device
     * sounds once per service run; devices with a changing random address are skipped, or one Apple device would sound again and again.
     */
    private fun playNewDeviceSound(o: io.github.tonyispht.devicealert.core.Observation) {
        if (heardAddresses.size > MAX_HEARD_ADDRESSES) heardAddresses.clear()
        if (!heardAddresses.add(o.address)) return
        if (container.appScanning() || !settings.newDeviceSound || !settings.soundEnabled) return
        if (hidden.contains(o.address) || ignored.contains(o.address) || io.github.tonyispht.devicealert.core.AppleGrouping.isRandomAddress(o.address)) return
        if (!hideRules.isEmpty()) {
            val type = container.deviceIdentifier.identify(
                io.github.tonyispht.devicealert.core.devicedb.AdvertisementInfo(o.address, o.scanRecordName ?: o.cachedName, o.manufacturerHex, o.serviceUuids),
            ).type
            if (hideRules.hides(listOf(o.scanRecordName, o.cachedName), type)) return
        }
        io.github.tonyispht.devicealert.alert.NewDeviceSound.get(this)
            .play(io.github.tonyispht.devicealert.core.NewDeviceSoundKind.parse(settings.newDeviceSoundKind))
    }

    /** Unknown-tracker alert: a tracker-type signal that stays near for a long time. */
    private fun checkTracker(o: io.github.tonyispht.devicealert.core.Observation) {
        if (o.manufacturerHex.isEmpty() && o.serviceUuids.isEmpty()) return
        if (ignored.contains(o.address)) return
        val identity = container.deviceIdentifier.identify(
            io.github.tonyispht.devicealert.core.devicedb.AdvertisementInfo(o.address, o.scanRecordName ?: o.cachedName, o.manufacturerHex, o.serviceUuids),
        )
        if (!io.github.tonyispht.devicealert.core.TrackerWatch.isTracker(identity)) return
        val place = container.guardController.placeFix
        if (!trackerWatch.onSighting(o.address, o.rssi, MonotonicClock.nowMillis(), place?.id, place?.saved == true, requireMovement = true)) return
        val entry = WatchEntry(
            id = io.github.tonyispht.devicealert.core.TrackerWatch.ALERT_LABEL_ENTRY_ID,
            label = getString(R.string.tracker_alert_label, identity.title ?: ""),
            matchType = io.github.tonyispht.devicealert.core.MatchType.DEVICE_RULE,
            matchValue = "TRACKER",
            cooldownSeconds = 0,
        )
        val address = io.github.tonyispht.devicealert.core.MacAddress.normalize(o.address) ?: o.address
        val why = listOf(
            "A tracker-type device (${identity.title ?: "tag"}) has stayed near you for 10 minutes or more",
            if (place?.saved == true) "It was with you before you got to ${place.name}" else "You are not at a place the guard has learned, or it moved with you",
            "Signal ${o.rssi} dBm",
        )
        onDetection(Detection(entry, address, o.scanRecordName, o.rssi, io.github.tonyispht.devicealert.core.AlertKind.TRACKER, why, listOf(address)))
    }

    private fun onDetection(detection: Detection) {
        container.eventLog.add("detection alerted")
        container.monitoringState.update {
            it.copy(
                lastDetection = LastDetection(
                    label = detection.entry.label,
                    address = detection.address,
                    advertisedName = detection.advertisedName,
                    rssi = detection.rssi,
                    wallTimeMillis = System.currentTimeMillis(),
                ),
            )
        }
        container.alertCoordinator.onDetection(detection)
        publish()
    }

    /** Pushes current devices to the UI state and refreshes the notification. */
    private fun publish() {
        container.monitoringState.update { it.copy(devices = processor.currentDevices()) }
        val snap = container.monitoringState.snapshot.value
        if (snap.scanner != lastLoggedStatus) {
            lastLoggedStatus = snap.scanner
            container.eventLog.add("scanner status: ${snap.scanner}")
        }
        if (snap.lastError != lastLoggedError) {
            lastLoggedError = snap.lastError
            snap.lastError?.let { container.eventLog.add("error: $it") }
        }
        notifications.update(container.monitoringState.snapshot.value)
    }

    private fun stopMonitoring() {
        // Use the app scope: this service's scope is cancelled in onDestroy, before the write could finish.
        container.eventLog.add("monitoring stopped by user")
        container.appScope.launch { container.settingsRepository.setMonitoringDesired(false) }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun registerReceivers() {
        if (receiversRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(LocationManager.MODE_CHANGED_ACTION)
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(this, systemReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiversRegistered = true
    }

    private fun unregisterReceivers() {
        if (!receiversRegistered) return
        runCatching { unregisterReceiver(systemReceiver) }
        receiversRegistered = false
    }

    companion object {
        /** A watched car must be unheard this long before it alerts again. */
        private const val WIFI_GONE_MILLIS = 35 * 60_000L

        private const val ACTION_START = "io.github.tonyispht.devicealert.action.START"
        private const val ACTION_STOP = "io.github.tonyispht.devicealert.action.STOP"
        private const val EDIT_DEBOUNCE_MILLIS = 500L
        private const val PUBLISH_PERIOD_MILLIS = 5_000L
        private const val MAX_HEARD_ADDRESSES = 5_000

        fun startIntent(context: Context) = Intent(context, MonitoringService::class.java).setAction(ACTION_START)

        fun stopIntent(context: Context) = Intent(context, MonitoringService::class.java).setAction(ACTION_STOP)

        /**
         * Call from a visible user action. Records that monitoring is wanted, then starts the service.
         * Returns false if Android refused to start it.
         */
        fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(context, startIntent(context))
            true
        } catch (e: Exception) {
            false
        }

        fun stop(context: Context) {
            context.startService(stopIntent(context))
        }
    }
}
