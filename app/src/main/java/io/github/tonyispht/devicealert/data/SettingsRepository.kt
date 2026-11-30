package io.github.tonyispht.devicealert.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.tonyispht.devicealert.core.AppSettings
import io.github.tonyispht.devicealert.core.MAX_GONE_SECONDS
import io.github.tonyispht.devicealert.core.MIN_GONE_SECONDS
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
        )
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

    private object Keys {
        val MONITORING_DESIRED = booleanPreferencesKey("monitoring_desired")
        val SCAN_MODE = stringPreferencesKey("scan_mode")
        val GONE_SECONDS = intPreferencesKey("gone_seconds")
    }
}
