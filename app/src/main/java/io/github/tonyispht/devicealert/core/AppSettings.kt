package io.github.tonyispht.devicealert.core

enum class ScanModeSetting { LOW_LATENCY, BALANCED, LOW_POWER }

const val DEFAULT_GONE_SECONDS = 60
const val MIN_GONE_SECONDS = 10
const val MAX_GONE_SECONDS = 3_600

/** User settings. Stored with DataStore; see SettingsRepository. */
data class AppSettings(
    /** True from the user's Start until the user's Stop. The service restores itself from this. */
    val monitoringDesired: Boolean = false,
    val scanMode: ScanModeSetting = ScanModeSetting.BALANCED,
    val goneSeconds: Int = DEFAULT_GONE_SECONDS,
)
