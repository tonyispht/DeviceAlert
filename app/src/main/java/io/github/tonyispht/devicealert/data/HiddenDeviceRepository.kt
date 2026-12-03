package io.github.tonyispht.devicealert.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.tonyispht.devicealert.core.IgnoredDevices
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.hiddenStore: DataStore<Preferences> by preferencesDataStore(name = "hidden_devices")

/** Stores the devices the user chose to ignore: they are left out of the scanner list and never play the new-device sound. */
class HiddenDeviceRepository(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.hiddenStore)

    val hidden: Flow<IgnoredDevices> = store.data.map { IgnoredDevices.parse(it[KEY]) }

    suspend fun add(address: String, label: String) = update { it.with(address, label) }

    suspend fun remove(address: String) = update { it.without(address) }

    private suspend fun update(change: (IgnoredDevices) -> IgnoredDevices) {
        store.edit { prefs -> prefs[KEY] = change(IgnoredDevices.parse(prefs[KEY])).serialize() }
    }

    private companion object {
        val KEY = stringPreferencesKey("hidden")
    }
}
