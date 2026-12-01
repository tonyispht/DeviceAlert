package io.github.tonyispht.devicealert.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.tonyispht.devicealert.core.UserRule
import io.github.tonyispht.devicealert.core.UserRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.userRulesStore: DataStore<Preferences> by preferencesDataStore(name = "user_rules")

/** Rules the user taught the app ("this is a ..."), kept on the phone. */
class UserRuleRepository(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.userRulesStore)

    val rules: Flow<List<UserRule>> = store.data.map { UserRules.parse(it[KEY]) }

    suspend fun add(rule: UserRule) {
        store.edit { it[KEY] = UserRules.serialize(UserRules.add(UserRules.parse(it[KEY]), rule)) }
    }

    suspend fun remove(rule: UserRule) {
        store.edit { it[KEY] = UserRules.serialize(UserRules.parse(it[KEY]).filterNot { r -> r == rule }) }
    }

    private companion object { val KEY = stringPreferencesKey("rules") }
}
