package io.github.tonyispht.devicealert.core

enum class ScanModeSetting { LOW_LATENCY, BALANCED, LOW_POWER }

const val DEFAULT_GONE_SECONDS = 60
const val MIN_GONE_SECONDS = 10
const val MAX_GONE_SECONDS = 3_600

const val DEFAULT_ALERT_SECONDS = 10
const val MIN_ALERT_SECONDS = 1
const val MAX_ALERT_SECONDS = 120

const val DEFAULT_SNOOZE_MINUTES = 30
const val MIN_SNOOZE_MINUTES = 1
const val MAX_SNOOZE_MINUTES = 1_440

/** User settings. Stored with DataStore; see SettingsRepository. */
data class AppSettings(
    /** True from the user's Start until the user's Stop. The service restores itself from this. */
    val monitoringDesired: Boolean = false,
    val scanMode: ScanModeSetting = ScanModeSetting.BALANCED,
    val goneSeconds: Int = DEFAULT_GONE_SECONDS,
    /** Content or system sound URI as text; null means the default alarm sound. */
    val soundUri: String? = null,
    val alertSeconds: Int = DEFAULT_ALERT_SECONDS,
    /** Master switch for alert sounds. Off keeps vibration, flash and notifications. */
    val soundEnabled: Boolean = true,
    /** Play a short sound each time a new device is found (off by default). */
    val newDeviceSound: Boolean = false,
    /** Connect briefly to unnamed devices in the scanner list to read the name they only give out over a connection. */
    val autoReadNames: Boolean = true,
    /** Name of the chosen [NewDeviceSoundKind]; the whoosh by default. */
    val newDeviceSoundKind: String = NewDeviceSoundKind.DEFAULT.name,
    val vibrate: Boolean = true,
    val snoozeMinutes: Int = DEFAULT_SNOOZE_MINUTES,
    /** Optional Classic Bluetooth discovery, off by default. */
    val classicDiscovery: Boolean = false,
    /** Pulsing neon red border that wakes the screen on an alert. */
    val screenFlash: Boolean = true,
    /** Look for a new release when the app opens, at most once a day. Off by default; needs internet. */
    val autoUpdateCheck: Boolean = false,
    /** Offer pre-releases too. On while every release is a pre-release. */
    val updatePrereleases: Boolean = true,
    val lastUpdateCheckMillis: Long = 0L,
    /** Alert when a tracker-type signal stays near for a long time. Off by default; scans broadly while the screen is on. */
    val trackerAlerts: Boolean = false,
    /** Also watch for trackers with the screen off, through hardware filters for Apple and Samsung. Uses more battery. */
    val trackerScreenOff: Boolean = false,
    /** Names of [DeviceCategory] values to watch in whole, in addition to the watch list. */
    val watchedCategories: Set<String> = emptySet(),
    /** Most devices kept in the collection. Favorites are never removed. */
    val collectionCap: Int = CollectionRetention.DEFAULT_CAP,
    /** Forget collected devices not seen for this many days (favorites excepted). 0 keeps them forever. */
    val collectionMaxAgeDays: Int = 0,
    /** Keep the screen on while the app is open. Off by default; uses more battery. */
    val keepScreenOn: Boolean = false,
    /** List nearby Wi-Fi networks that look like they belong to vehicles (Vehicles screen). Off by default. */
    val vehicleWifi: Boolean = false,
    /** Scanner list as one small-text line per device instead of several lines. Off by default. */
    val singleLineList: Boolean = false,
    /** Also scan through a USB Bluetooth adapter when one is plugged in. Off by default. */
    val externalAdapter: Boolean = false,
    /** Keep the phone awake while the monitoring service scans through the adapter, so it keeps working with the screen off. */
    val externalAdapterWakeLock: Boolean = true,
    /** Note where the phone was when it heard each device (Map screen). Off by default; uses GPS while scanning. */
    val locationLog: Boolean = false,
    /** Draw OpenStreetMap streets behind the map. Off by default; downloads the area on screen from the internet. */
    val mapStreets: Boolean = false,
    /** Follower memory on the Safety screen: remember what has been near, across days. */
    val followMemory: Boolean = true,
)
