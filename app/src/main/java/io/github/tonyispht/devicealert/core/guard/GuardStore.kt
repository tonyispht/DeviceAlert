package io.github.tonyispht.devicealert.core.guard

import android.content.Context

/** Remembers the guard's switches and the learned baseline. Plain SharedPreferences; nothing leaves the phone. */
class GuardStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("guard", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(v) { prefs.edit().putBoolean("enabled", v).apply() }

    var config: GuardConfig
        get() = GuardConfig(
            learnSeconds = prefs.getInt("learn", GuardEngine.LEARN_SECONDS),
            baselineAlert = prefs.getBoolean("baselineAlert", true),
            follow = prefs.getBoolean("follow", true),
            followPlaces = prefs.getInt("followPlaces", 3),
            followMinutes = prefs.getInt("followMinutes", 20),
        )
        set(v) {
            prefs.edit().putInt("learn", v.learnSeconds).putBoolean("baselineAlert", v.baselineAlert).putBoolean("follow", v.follow)
                .putInt("followPlaces", v.followPlaces).putInt("followMinutes", v.followMinutes).apply()
        }

    var baseline: Set<String>
        get() = prefs.getStringSet("baseline", emptySet()).orEmpty().toSet()
        set(v) { prefs.edit().putStringSet("baseline", v).apply() }
}
