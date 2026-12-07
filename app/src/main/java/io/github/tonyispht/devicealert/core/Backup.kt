package io.github.tonyispht.devicealert.core

import io.github.tonyispht.devicealert.core.guard.GuardConfig
import io.github.tonyispht.devicealert.core.guard.PlaceCodec
import io.github.tonyispht.devicealert.core.guard.SavedPlace

/** Everything about how the app is set up that is not a list of devices. */
data class BackupExtras(
    val settings: Map<String, String> = emptyMap(),
    val guardEnabled: Boolean? = null,
    val guardConfig: GuardConfig? = null,
    val places: List<SavedPlace> = emptyList(),
    val clusters: Map<String, String> = emptyMap(),
)

data class BackupData(
    val entries: List<WatchEntry>,
    val names: DeviceNames,
    val ignored: IgnoredDevices = IgnoredDevices(),
    /** Names and model numbers read from devices, by address. */
    val readNames: Map<String, String> = emptyMap(),
    val readModels: Map<String, String> = emptyMap(),
    val sensorRules: List<SensorRule> = emptyList(),
    /** The device collection and its daily history. */
    val collection: List<CollectionRecord> = emptyList(),
    val collectionDays: List<CollectionDay> = emptyList(),
    /** Devices hidden from the scanner list, and hide rules by name, type or category. */
    val hidden: IgnoredDevices = IgnoredDevices(),
    val hideRules: HideRules = HideRules(),
    val extras: BackupExtras = BackupExtras(),
)

/** What a restore would do. Nothing is stored until the caller applies it. */
data class RestorePlan(
    val entries: List<WatchEntry>,
    val duplicates: Int,
    val invalid: Int,
    val names: DeviceNames,
    val ignored: IgnoredDevices = IgnoredDevices(),
    val readNames: Map<String, String> = emptyMap(),
    val readModels: Map<String, String> = emptyMap(),
    val sensorRules: List<SensorRule> = emptyList(),
    val collection: List<CollectionRecord> = emptyList(),
    val collectionDays: List<CollectionDay> = emptyList(),
    /** Devices hidden from the scanner list, and hide rules by name, type or category. */
    val hidden: IgnoredDevices = IgnoredDevices(),
    val hideRules: HideRules = HideRules(),
    val extras: BackupExtras = BackupExtras(),
)

/**
 * One text file with the watch list (all options), the device names and how the app is set up. A custom sound is stored
 * as a pointer to a file on the phone, so on restore it is kept only if that file can still be opened.
 */
object Backup {
    const val HEADER = "DeviceAlert backup v1"

    fun isBackup(text: String): Boolean = text.trimStart(Char(0xFEFF), ' ', '\n', '\r').startsWith(HEADER)

    private fun tidy(s: String) = s.replace(Regex("[\\t\\r\\n]+"), " ").trim()

    fun format(
        entries: List<WatchEntry>,
        names: DeviceNames,
        ignored: IgnoredDevices = IgnoredDevices(),
        readNames: Map<String, String> = emptyMap(),
        readModels: Map<String, String> = emptyMap(),
        sensorRules: List<SensorRule> = emptyList(),
        collection: List<CollectionRecord> = emptyList(),
        collectionDays: List<CollectionDay> = emptyList(),
        hidden: IgnoredDevices = IgnoredDevices(),
        hideRules: HideRules = HideRules(),
        extras: BackupExtras = BackupExtras(),
    ): String = buildString {
        appendLine(HEADER)
        for (e in entries) {
            appendLine(
                listOf(
                    "E", DeviceNames.clean(e.label), e.matchType.name, e.matchValue.replace(Regex("[\\t\\r\\n]+"), " "),
                    if (e.nameContains) "1" else "0", if (e.nameIgnoreCase) "1" else "0",
                    e.cooldownSeconds.toString(), e.minRssi?.toString().orEmpty(), if (e.enabled) "1" else "0",
                    tidy(e.soundUri.orEmpty()),
                ).joinToString("\t"),
            )
        }
        val n = names.serialize()
        if (n.isNotEmpty()) appendLine(n)
        val i = ignored.serialize()
        if (i.isNotEmpty()) appendLine(i)
        readNames.forEach { (a, n) -> appendLine(listOf("R", a, tidy(n)).joinToString("\t")) }
        readModels.forEach { (a, m) -> appendLine(listOf("M", a, tidy(m)).joinToString("\t")) }
        for (r in sensorRules) {
            appendLine(listOf("S", r.address, tidy(r.deviceLabel), r.kind.name, r.op.name, r.threshold.toString(), if (r.enabled) "1" else "0").joinToString("\t"))
        }
        collection.forEach { appendLine(CollectionBackup.formatDevice(it)) }
        collectionDays.forEach { appendLine(CollectionBackup.formatDay(it)) }
        // Own prefixes: "I" and "R" are taken by "this is mine" devices and read names.
        hidden.entries.forEach { appendLine(listOf("H", it.address, tidy(it.label)).joinToString("\t")) }
        hideRules.rules.forEach { appendLine(listOf("X", it.kind.name, tidy(it.value)).joinToString("\t")) }
        extras.settings.forEach { (k, v) -> appendLine(listOf("P", k, tidy(v)).joinToString("\t")) }
        extras.guardEnabled?.let { appendLine("G\tenabled\t$it") }
        extras.guardConfig?.let { c ->
            appendLine("G\tlearnSeconds\t${c.learnSeconds}")
            appendLine("G\tbaselineAlert\t${c.baselineAlert}")
            appendLine("G\tfollow\t${c.follow}")
            appendLine("G\tfollowPlaces\t${c.followPlaces}")
            appendLine("G\tfollowMinutes\t${c.followMinutes}")
        }
        extras.places.forEach { appendLine("L\t" + PlaceCodec.encode(it)) }
        // Values may use the unit separator, which [tidy] leaves alone.
        extras.clusters.forEach { (k, v) -> appendLine(listOf("K", k, v).joinToString("\t")) }
    }

    private const val MAX_PLACES = 100

    private fun guardConfig(map: Map<String, String>): GuardConfig? {
        if (map.keys.none { it != "enabled" }) return null
        val d = GuardConfig()
        return GuardConfig(
            learnSeconds = map["learnSeconds"]?.toIntOrNull()?.coerceIn(60, 1800) ?: d.learnSeconds,
            baselineAlert = map["baselineAlert"]?.toBooleanStrictOrNull() ?: d.baselineAlert,
            follow = map["follow"]?.toBooleanStrictOrNull() ?: d.follow,
            followPlaces = map["followPlaces"]?.toIntOrNull()?.coerceIn(2, 8) ?: d.followPlaces,
            followMinutes = map["followMinutes"]?.toIntOrNull()?.coerceIn(5, 120) ?: d.followMinutes,
        )
    }

    fun parse(text: String): BackupData? {
        if (!isBackup(text)) return null
        val entries = mutableListOf<WatchEntry>()
        val nameLines = StringBuilder()
        val ignoredLines = StringBuilder()
        val readNames = LinkedHashMap<String, String>()
        val readModels = LinkedHashMap<String, String>()
        val rules = mutableListOf<SensorRule>()
        val collection = mutableListOf<CollectionRecord>()
        val collectionDays = mutableListOf<CollectionDay>()
        val hiddenLines = StringBuilder()
        val hideRuleLines = StringBuilder()
        val settings = LinkedHashMap<String, String>()
        val guard = LinkedHashMap<String, String>()
        val places = mutableListOf<SavedPlace>()
        val clusters = LinkedHashMap<String, String>()
        text.lineSequence().drop(1).forEach { line ->
            val p = line.split("\t")
            when (p.firstOrNull()) {
                "E" -> if (p.size >= 9) {
                    val type = runCatching { MatchType.valueOf(p[2]) }.getOrNull() ?: return@forEach
                    entries += WatchEntry(
                        label = p[1], matchType = type, matchValue = p[3],
                        nameContains = p[4] == "1", nameIgnoreCase = p[5] == "1",
                        cooldownSeconds = p[6].toIntOrNull() ?: DEFAULT_COOLDOWN_SECONDS,
                        minRssi = p[7].toIntOrNull(), enabled = p[8] == "1",
                        soundUri = p.getOrNull(9)?.ifBlank { null },
                    )
                }
                "A", "N" -> nameLines.appendLine(line)
                "I" -> ignoredLines.appendLine(line)
                "P" -> if (p.size >= 3) settings[p[1]] = p[2]
                "G" -> if (p.size >= 3) guard[p[1]] = p[2]
                "L" -> if (places.size < MAX_PLACES) PlaceCodec.decode(line.removePrefix("L\t"))?.let { places += it }
                "K" -> if (p.size >= 3) clusters[p[1]] = p[2]
                "H" -> if (p.size >= 2) hiddenLines.appendLine(listOf("I", p[1], p.getOrElse(2) { "" }).joinToString("\t"))
                "X" -> if (p.size >= 3) hideRuleLines.appendLine(listOf("R", p[1], p[2]).joinToString("\t"))
                "R" -> if (p.size >= 3 && p[1].isNotBlank() && p[2].isNotBlank()) readNames[p[1]] = p[2]
                "M" -> if (p.size >= 3 && p[1].isNotBlank() && p[2].isNotBlank()) readModels[p[1]] = p[2]
                "C" -> if (collection.size < CollectionBackup.MAX_ROWS) CollectionBackup.parseDevice(p)?.let { collection += it }
                "D" -> if (collectionDays.size < CollectionBackup.MAX_DAY_ROWS) CollectionBackup.parseDay(p)?.let { collectionDays += it }
                "S" -> if (p.size >= 7) {
                    val kind = SensorKind.parse(p[3])
                    val op = SensorOp.entries.firstOrNull { it.name == p[4] }
                    val threshold = p[5].toDoubleOrNull()
                    if (p[1].isNotBlank() && kind != null && op != null && threshold != null) {
                        rules += SensorRule(0, p[1], p[2], kind, op, threshold, p[6] == "1")
                    }
                }
            }
        }
        return BackupData(
            entries, DeviceNames.parse(nameLines.toString()), IgnoredDevices.parse(ignoredLines.toString()), readNames, readModels, rules,
            collection, collectionDays, IgnoredDevices.parse(hiddenLines.toString()), HideRules.parse(hideRuleLines.toString()),
            BackupExtras(settings, guard["enabled"]?.toBooleanStrictOrNull(), guardConfig(guard), places, clusters),
        )
    }

    /** Checks each entry like a hand-made one and drops duplicates of what is already on the list. */
    fun plan(data: BackupData, existing: List<WatchEntry>): RestorePlan {
        val accepted = mutableListOf<WatchEntry>()
        var duplicates = 0
        var invalid = 0
        for (e in data.entries) {
            val draft = WatchEntryDraft(
                label = e.label, matchType = e.matchType, matchValue = e.matchValue,
                nameContains = e.nameContains, nameIgnoreCase = e.nameIgnoreCase,
                cooldownText = e.cooldownSeconds.toString(), minRssiText = e.minRssi?.toString().orEmpty(), enabled = e.enabled, soundUri = e.soundUri,
            )
            val pending = accepted.mapIndexed { i, a -> a.copy(id = -(i + 1).toLong()) }
            val r = WatchEntryValidator.validate(draft, existing + pending)
            val ok = r.entry
            when {
                ok != null -> accepted += ok
                r.errors.any { it == ValidationError.MAC_DUPLICATE || it == ValidationError.NAME_DUPLICATE || it == ValidationError.PREFIX_DUPLICATE || it == ValidationError.RULE_DUPLICATE } -> duplicates++
                else -> invalid++
            }
        }
        return RestorePlan(accepted, duplicates, invalid, data.names, data.ignored, data.readNames, data.readModels, data.sensorRules, data.collection, data.collectionDays, data.hidden, data.hideRules, data.extras)
    }
}
