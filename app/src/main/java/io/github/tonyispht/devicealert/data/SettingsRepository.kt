package io.github.tonyispht.devicealert.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.tonyispht.devicealert.core.AppSettings
import io.github.tonyispht.devicealert.core.CollectionRetention
import io.github.tonyispht.devicealert.core.MAX_ALERT_SECONDS
import io.github.tonyispht.devicealert.core.MAX_GONE_SECONDS
import io.github.tonyispht.devicealert.core.MAX_SNOOZE_MINUTES
import io.github.tonyispht.devicealert.core.MIN_ALERT_SECONDS
import io.github.tonyispht.devicealert.core.MIN_GONE_SECONDS
import io.github.tonyispht.devicealert.core.MIN_SNOOZE_MINUTES
import io.github.tonyispht.devicealert.core.ScanModeSetting
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val store: DataStore<Preferences>) {

    constructor(context: Context) : this(context.applicationContext.settingsDataStore)

    val settings: Flow<AppSettings> = store.data.map { p ->
        val defaults = AppSettings()
        AppSettings(
            monitoringDesired = p[Keys.MONITORING_DESIRED] ?: defaults.monitoringDesired,
            scanMode = p[Keys.SCAN_MODE]
                ?.let { name -> runCatching { ScanModeSetting.valueOf(name) }.getOrNull() }
                ?: defaults.scanMode,
            goneSeconds = (p[Keys.GONE_SECONDS] ?: defaults.goneSeconds).coerceIn(MIN_GONE_SECONDS, MAX_GONE_SECONDS),
            soundUri = p[Keys.SOUND_URI],
            alertSeconds = (p[Keys.ALERT_SECONDS] ?: defaults.alertSeconds).coerceIn(MIN_ALERT_SECONDS, MAX_ALERT_SECONDS),
            soundEnabled = p[Keys.SOUND_ENABLED] ?: defaults.soundEnabled,
            newDeviceSound = p[Keys.NEW_DEVICE_SOUND] ?: defaults.newDeviceSound,
            autoReadNames = p[Keys.AUTO_READ_NAMES] ?: defaults.autoReadNames,
            newDeviceSoundKind = p[Keys.NEW_DEVICE_SOUND_KIND] ?: defaults.newDeviceSoundKind,
            vibrate = p[Keys.VIBRATE] ?: defaults.vibrate,
            classicDiscovery = p[Keys.CLASSIC] ?: defaults.classicDiscovery,
            screenFlash = p[Keys.SCREEN_FLASH] ?: defaults.screenFlash,
            trackerAlerts = p[Keys.TRACKER] ?: defaults.trackerAlerts,
            trackerScreenOff = p[Keys.TRACKER_OFF] ?: defaults.trackerScreenOff,
            watchedCategories = p[Keys.WATCHED_CATEGORIES] ?: defaults.watchedCategories,
            autoUpdateCheck = p[Keys.AUTO_UPDATE] ?: defaults.autoUpdateCheck,
            updatePrereleases = p[Keys.UPDATE_PRE] ?: defaults.updatePrereleases,
            lastUpdateCheckMillis = p[Keys.LAST_UPDATE_CHECK] ?: defaults.lastUpdateCheckMillis,
            snoozeMinutes = (p[Keys.SNOOZE_MINUTES] ?: defaults.snoozeMinutes).coerceIn(MIN_SNOOZE_MINUTES, MAX_SNOOZE_MINUTES),
            collectionCap = p[Keys.COLLECTION_CAP]?.takeIf { it in CollectionRetention.CAPS } ?: defaults.collectionCap,
            collectionMaxAgeDays = p[Keys.COLLECTION_AGE]?.takeIf { it in CollectionRetention.AGE_DAYS } ?: defaults.collectionMaxAgeDays,
            keepScreenOn = p[Keys.KEEP_SCREEN_ON] ?: defaults.keepScreenOn,
            vehicleWifi = p[Keys.VEHICLE_WIFI] ?: defaults.vehicleWifi,
            singleLineList = p[Keys.SINGLE_LINE] ?: defaults.singleLineList,
            externalAdapter = p[Keys.EXTERNAL_ADAPTER] ?: defaults.externalAdapter,
            externalAdapterWakeLock = p[Keys.EXTERNAL_ADAPTER_WAKE] ?: defaults.externalAdapterWakeLock,
            locationLog = p[Keys.LOCATION_LOG] ?: defaults.locationLog,
            mapStreets = p[Keys.MAP_STREETS] ?: defaults.mapStreets,
            followMemory = p[Keys.FOLLOW_MEMORY] ?: defaults.followMemory,
        )
    }

    /** Writes every setting a backup carries. Range checks are the same as for the single setters. */
    suspend fun restore(s: AppSettings) {
        setScanMode(s.scanMode)
        setGoneSeconds(s.goneSeconds)
        setSoundUri(s.soundUri)
        setAlertSeconds(s.alertSeconds)
        setSoundEnabled(s.soundEnabled)
        setNewDeviceSound(s.newDeviceSound)
        setAutoReadNames(s.autoReadNames)
        setNewDeviceSoundKind(s.newDeviceSoundKind)
        setVibrate(s.vibrate)
        setSnoozeMinutes(s.snoozeMinutes)
        setClassicDiscovery(s.classicDiscovery)
        setScreenFlash(s.screenFlash)
        setAutoUpdateCheck(s.autoUpdateCheck)
        setUpdatePrereleases(s.updatePrereleases)
        setTrackerAlerts(s.trackerAlerts)
        setTrackerScreenOff(s.trackerScreenOff)
        s.watchedCategories.forEach { setCategoryWatched(it, true) }
        setCollectionCap(s.collectionCap)
        setCollectionMaxAgeDays(s.collectionMaxAgeDays)
        setKeepScreenOn(s.keepScreenOn)
        setVehicleWifi(s.vehicleWifi)
        setSingleLineList(s.singleLineList)
        setExternalAdapter(s.externalAdapter)
        setExternalAdapterWakeLock(s.externalAdapterWakeLock)
        setLocationLog(s.locationLog)
        setMapStreets(s.mapStreets)
        setFollowMemory(s.followMemory)
    }

    suspend fun setLocationLog(value: Boolean) {
        store.edit { it[Keys.LOCATION_LOG] = value }
    }

    suspend fun setMapStreets(value: Boolean) {
        store.edit { it[Keys.MAP_STREETS] = value }
    }

    suspend fun setExternalAdapter(value: Boolean) {
        store.edit { it[Keys.EXTERNAL_ADAPTER] = value }
    }

    suspend fun setExternalAdapterWakeLock(value: Boolean) {
        store.edit { it[Keys.EXTERNAL_ADAPTER_WAKE] = value }
    }

    suspend fun setCollectionCap(value: Int) {
        if (value in CollectionRetention.CAPS) store.edit { it[Keys.COLLECTION_CAP] = value }
    }

    suspend fun setCollectionMaxAgeDays(days: Int) {
        if (days in CollectionRetention.AGE_DAYS) store.edit { it[Keys.COLLECTION_AGE] = days }
    }

    suspend fun setMonitoringDesired(value: Boolean) {
        store.edit { it[Keys.MONITORING_DESIRED] = value }
    }

    suspend fun setScanMode(mode: ScanModeSetting) {
        store.edit { it[Keys.SCAN_MODE] = mode.name }
    }

    suspend fun setGoneSeconds(seconds: Int) {
        store.edit { it[Keys.GONE_SECONDS] = seconds.coerceIn(MIN_GONE_SECONDS, MAX_GONE_SECONDS) }
    }

    /** Null selects the default alarm sound. */
    suspend fun setSoundUri(uri: String?) {
        store.edit { if (uri == null) it.remove(Keys.SOUND_URI) else it[Keys.SOUND_URI] = uri }
    }

    suspend fun setAlertSeconds(seconds: Int) {
        store.edit { it[Keys.ALERT_SECONDS] = seconds.coerceIn(MIN_ALERT_SECONDS, MAX_ALERT_SECONDS) }
    }

    suspend fun setAutoReadNames(value: Boolean) {
        store.edit { it[Keys.AUTO_READ_NAMES] = value }
    }

    suspend fun setNewDeviceSound(value: Boolean) {
        store.edit { it[Keys.NEW_DEVICE_SOUND] = value }
    }

    suspend fun setNewDeviceSoundKind(name: String) {
        store.edit { it[Keys.NEW_DEVICE_SOUND_KIND] = name }
    }

    suspend fun setSoundEnabled(value: Boolean) {
        store.edit { it[Keys.SOUND_ENABLED] = value }
    }

    suspend fun setVibrate(value: Boolean) {
        store.edit { it[Keys.VIBRATE] = value }
    }

    suspend fun setSnoozeMinutes(minutes: Int) {
        store.edit { it[Keys.SNOOZE_MINUTES] = minutes.coerceIn(MIN_SNOOZE_MINUTES, MAX_SNOOZE_MINUTES) }
    }

    suspend fun setAutoUpdateCheck(value: Boolean) {
        store.edit { it[Keys.AUTO_UPDATE] = value }
    }

    suspend fun setUpdatePrereleases(value: Boolean) {
        store.edit { it[Keys.UPDATE_PRE] = value }
    }

    suspend fun setLastUpdateCheck(millis: Long) {
        store.edit { it[Keys.LAST_UPDATE_CHECK] = millis }
    }

    suspend fun setClassicDiscovery(value: Boolean) {
        store.edit { it[Keys.CLASSIC] = value }
    }

    suspend fun setTrackerScreenOff(value: Boolean) {
        store.edit { it[Keys.TRACKER_OFF] = value }
    }

    suspend fun setCategoryWatched(name: String, watched: Boolean) {
        store.edit { it[Keys.WATCHED_CATEGORIES] = (it[Keys.WATCHED_CATEGORIES] ?: emptySet()).let { s -> if (watched) s + name else s - name } }
    }

    suspend fun setTrackerAlerts(value: Boolean) {
        store.edit { it[Keys.TRACKER] = value }
    }

    suspend fun setKeepScreenOn(value: Boolean) {
        store.edit { it[Keys.KEEP_SCREEN_ON] = value }
    }

    suspend fun setSingleLineList(value: Boolean) {
        store.edit { it[Keys.SINGLE_LINE] = value }
    }

    suspend fun setVehicleWifi(value: Boolean) {
        store.edit { it[Keys.VEHICLE_WIFI] = value }
    }

    suspend fun setScreenFlash(value: Boolean) {
        store.edit { it[Keys.SCREEN_FLASH] = value }
    }

    suspend fun setFollowMemory(value: Boolean) {
        store.edit { it[Keys.FOLLOW_MEMORY] = value }
    }

    private object Keys {
        val LOCATION_LOG = booleanPreferencesKey("location_log")
        val MAP_STREETS = booleanPreferencesKey("map_streets")
        val EXTERNAL_ADAPTER = booleanPreferencesKey("external_adapter")
        val EXTERNAL_ADAPTER_WAKE = booleanPreferencesKey("external_adapter_wake_lock")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val VEHICLE_WIFI = booleanPreferencesKey("vehicle_wifi")
        val SINGLE_LINE = booleanPreferencesKey("single_line_list")
        val COLLECTION_CAP = intPreferencesKey("collection_cap")
        val COLLECTION_AGE = intPreferencesKey("collection_max_age_days")
        val TRACKER_OFF = booleanPreferencesKey("tracker_screen_off")
        val FOLLOW_MEMORY = booleanPreferencesKey("follow_memory")
        val TRACKER = booleanPreferencesKey("tracker_alerts")
        val WATCHED_CATEGORIES = stringSetPreferencesKey("watched_categories")
        val SCREEN_FLASH = booleanPreferencesKey("screen_flash")
        val CLASSIC = booleanPreferencesKey("classic_discovery")
        val AUTO_UPDATE = booleanPreferencesKey("auto_update_check")
        val UPDATE_PRE = booleanPreferencesKey("update_prereleases")
        val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check")
        val MONITORING_DESIRED = booleanPreferencesKey("monitoring_desired")
        val SCAN_MODE = stringPreferencesKey("scan_mode")
        val GONE_SECONDS = intPreferencesKey("gone_seconds")
        val SOUND_URI = stringPreferencesKey("sound_uri")
        val ALERT_SECONDS = intPreferencesKey("alert_seconds")
        val VIBRATE = booleanPreferencesKey("vibrate")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val NEW_DEVICE_SOUND = booleanPreferencesKey("new_device_sound")
        val AUTO_READ_NAMES = booleanPreferencesKey("auto_read_names")
        val NEW_DEVICE_SOUND_KIND = stringPreferencesKey("new_device_sound_kind")
        val SNOOZE_MINUTES = intPreferencesKey("snooze_minutes")
    }
}
