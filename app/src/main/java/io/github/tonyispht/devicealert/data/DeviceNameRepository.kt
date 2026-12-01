package io.github.tonyispht.devicealert.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.tonyispht.devicealert.core.DeviceNames
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.deviceNamesStore: DataStore<Preferences> by preferencesDataStore(name = "device_names")

/** Stores the names the user gave to devices, so they are shown again after a restart. */
class DeviceNameRepository(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.deviceNamesStore)

    val names: Flow<DeviceNames> = store.data.map { DeviceNames.parse(it[KEY]) }

    suspend fun set(byAddress: Boolean, key: String, name: String) {
        store.edit { prefs ->
            val updated = DeviceNames.parse(prefs[KEY]).with(byAddress, key, name)
            prefs[KEY] = updated.serialize()
        }
    }

    /** Adds names from a backup. A name in the backup replaces one for the same address or advertised name. */
    suspend fun merge(incoming: DeviceNames) {
        store.edit { prefs ->
            val merged = incoming.entries.fold(DeviceNames.parse(prefs[KEY])) { acc, e -> acc.with(e.byAddress, e.key, e.name) }
            prefs[KEY] = merged.serialize()
        }
    }

    private companion object {
        val KEY = stringPreferencesKey("names")
    }
}
