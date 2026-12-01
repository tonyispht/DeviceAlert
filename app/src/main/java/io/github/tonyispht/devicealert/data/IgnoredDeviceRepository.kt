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

private val Context.ignoredStore: DataStore<Preferences> by preferencesDataStore(name = "ignored_devices")

/** Stores the devices marked "this is mine". */
class IgnoredDeviceRepository(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.ignoredStore)

    val ignored: Flow<IgnoredDevices> = store.data.map { IgnoredDevices.parse(it[KEY]) }

    suspend fun add(address: String, label: String) = update { it.with(address, label) }

    suspend fun remove(address: String) = update { it.without(address) }

    suspend fun merge(incoming: IgnoredDevices) = update { current ->
        incoming.entries.fold(current) { acc, e -> acc.with(e.address, e.label) }
    }

    private suspend fun update(change: (IgnoredDevices) -> IgnoredDevices) {
        store.edit { prefs -> prefs[KEY] = change(IgnoredDevices.parse(prefs[KEY])).serialize() }
    }

    private companion object {
        val KEY = stringPreferencesKey("ignored")
    }
}
