package io.github.tonyispht.devicealert.core

/** Settings as text pairs for the backup file. "Monitoring is on" and the last update check are not carried over. */
object SettingsBackup {
    fun toMap(s: AppSettings): Map<String, String> = buildMap {
        put("scanMode", s.scanMode.name)
        put("goneSeconds", s.goneSeconds.toString())
        s.soundUri?.let { put("soundUri", it) }
        put("alertSeconds", s.alertSeconds.toString())
        put("soundEnabled", s.soundEnabled.toString())
        put("newDeviceSound", s.newDeviceSound.toString())
        put("autoReadNames", s.autoReadNames.toString())
        put("newDeviceSoundKind", s.newDeviceSoundKind)
        put("vibrate", s.vibrate.toString())
        put("snoozeMinutes", s.snoozeMinutes.toString())
        put("classicDiscovery", s.classicDiscovery.toString())
        put("screenFlash", s.screenFlash.toString())
        put("autoUpdateCheck", s.autoUpdateCheck.toString())
        put("updatePrereleases", s.updatePrereleases.toString())
        put("trackerAlerts", s.trackerAlerts.toString())
        put("trackerScreenOff", s.trackerScreenOff.toString())
        put("watchedCategories", s.watchedCategories.joinToString(","))
        put("collectionCap", s.collectionCap.toString())
        put("collectionMaxAgeDays", s.collectionMaxAgeDays.toString())
        put("keepScreenOn", s.keepScreenOn.toString())
        put("vehicleWifi", s.vehicleWifi.toString())
        put("singleLineList", s.singleLineList.toString())
        put("externalAdapter", s.externalAdapter.toString())
        put("externalAdapterWakeLock", s.externalAdapterWakeLock.toString())
        put("locationLog", s.locationLog.toString())
        put("mapStreets", s.mapStreets.toString())
        put("followMemory", s.followMemory.toString())
    }

    /** [base] with whatever [map] holds. Missing or unreadable values keep what [base] has. */
    fun apply(base: AppSettings, map: Map<String, String>): AppSettings {
        fun bool(k: String, d: Boolean) = map[k]?.toBooleanStrictOrNull() ?: d
        fun int(k: String, d: Int) = map[k]?.toIntOrNull() ?: d
        return base.copy(
            scanMode = ScanModeSetting.entries.firstOrNull { it.name == map["scanMode"] } ?: base.scanMode,
            goneSeconds = int("goneSeconds", base.goneSeconds).coerceIn(MIN_GONE_SECONDS, MAX_GONE_SECONDS),
            soundUri = map["soundUri"] ?: base.soundUri,
            alertSeconds = int("alertSeconds", base.alertSeconds).coerceIn(MIN_ALERT_SECONDS, MAX_ALERT_SECONDS),
            soundEnabled = bool("soundEnabled", base.soundEnabled),
            newDeviceSound = bool("newDeviceSound", base.newDeviceSound),
            autoReadNames = bool("autoReadNames", base.autoReadNames),
            newDeviceSoundKind = map["newDeviceSoundKind"] ?: base.newDeviceSoundKind,
            vibrate = bool("vibrate", base.vibrate),
            snoozeMinutes = int("snoozeMinutes", base.snoozeMinutes).coerceIn(MIN_SNOOZE_MINUTES, MAX_SNOOZE_MINUTES),
            classicDiscovery = bool("classicDiscovery", base.classicDiscovery),
            screenFlash = bool("screenFlash", base.screenFlash),
            autoUpdateCheck = bool("autoUpdateCheck", base.autoUpdateCheck),
            updatePrereleases = bool("updatePrereleases", base.updatePrereleases),
            trackerAlerts = bool("trackerAlerts", base.trackerAlerts),
            trackerScreenOff = bool("trackerScreenOff", base.trackerScreenOff),
            watchedCategories = map["watchedCategories"]?.split(",")?.filterTo(HashSet()) { it.isNotBlank() } ?: base.watchedCategories,
            collectionCap = int("collectionCap", base.collectionCap),
            collectionMaxAgeDays = int("collectionMaxAgeDays", base.collectionMaxAgeDays),
            keepScreenOn = bool("keepScreenOn", base.keepScreenOn),
            vehicleWifi = bool("vehicleWifi", base.vehicleWifi),
            singleLineList = bool("singleLineList", base.singleLineList),
            externalAdapter = bool("externalAdapter", base.externalAdapter),
            externalAdapterWakeLock = bool("externalAdapterWakeLock", base.externalAdapterWakeLock),
            locationLog = bool("locationLog", base.locationLog),
            mapStreets = bool("mapStreets", base.mapStreets),
            followMemory = bool("followMemory", base.followMemory),
        )
    }
}
