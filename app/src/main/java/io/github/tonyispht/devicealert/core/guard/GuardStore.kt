package io.github.tonyispht.devicealert.core.guard

import android.content.Context

/** Remembers the guard's switches and taught places. Plain SharedPreferences; nothing leaves the phone. */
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

    var places: List<SavedPlace>
        get() = prefs.getStringSet("places", emptySet()).orEmpty().mapNotNull { PlaceCodec.decode(it) }.sortedBy { it.id }
        set(v) { prefs.edit().putStringSet("places", v.mapTo(HashSet()) { PlaceCodec.encode(it) }).remove("baseline").apply() }
}

/** One place as one line of text, for preferences and backups. Keys may hold commas and bars, so a control character separates them. */
object PlaceCodec {
    private const val ITEM = '\u001F'

    private fun clean(s: String) = s.filterNot { it == '\t' || it == '\n' || it == '\r' || it == ITEM }

    private fun join(set: Set<String>) = set.joinToString(ITEM.toString()) { clean(it) }

    private fun split(s: String) = s.split(ITEM).filterTo(LinkedHashSet()) { it.isNotEmpty() }

    fun encode(p: SavedPlace): String =
        listOf(p.id.toString(), clean(p.name), join(p.wifi), join(p.anchors), join(p.usual)).joinToString("\t")

    fun decode(line: String): SavedPlace? {
        val p = line.split("\t")
        if (p.size < 5) return null
        val id = p[0].toIntOrNull() ?: return null
        return SavedPlace(id, p[1], split(p[2]), split(p[3]), split(p[4]))
    }
}
