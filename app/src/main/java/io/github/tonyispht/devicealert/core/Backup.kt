package io.github.tonyispht.devicealert.core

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
)

/**
 * One text file with the watch list (all options) and the device names. The custom sound of an entry is not
 * included because a sound path only makes sense on the phone it came from.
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
    ): String = buildString {
        appendLine(HEADER)
        for (e in entries) {
            appendLine(
                listOf(
                    "E", DeviceNames.clean(e.label), e.matchType.name, e.matchValue.replace(Regex("[\\t\\r\\n]+"), " "),
                    if (e.nameContains) "1" else "0", if (e.nameIgnoreCase) "1" else "0",
                    e.cooldownSeconds.toString(), e.minRssi?.toString().orEmpty(), if (e.enabled) "1" else "0",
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
                    )
                }
                "A", "N" -> nameLines.appendLine(line)
                "I" -> ignoredLines.appendLine(line)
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
                cooldownText = e.cooldownSeconds.toString(), minRssiText = e.minRssi?.toString().orEmpty(), enabled = e.enabled,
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
        return RestorePlan(accepted, duplicates, invalid, data.names, data.ignored, data.readNames, data.readModels, data.sensorRules, data.collection, data.collectionDays, data.hidden, data.hideRules)
    }
}
