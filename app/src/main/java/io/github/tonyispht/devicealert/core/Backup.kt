package io.github.tonyispht.devicealert.core

data class BackupData(val entries: List<WatchEntry>, val names: DeviceNames, val ignored: IgnoredDevices = IgnoredDevices())

/** What a restore would do. Nothing is stored until the caller applies it. */
data class RestorePlan(
    val entries: List<WatchEntry>,
    val duplicates: Int,
    val invalid: Int,
    val names: DeviceNames,
    val ignored: IgnoredDevices = IgnoredDevices(),
)

/**
 * One text file with the watch list (all options) and the device names. The custom sound of an entry is not
 * included because a sound path only makes sense on the phone it came from.
 */
object Backup {
    const val HEADER = "DeviceAlert backup v1"

    fun isBackup(text: String): Boolean = text.trimStart(Char(0xFEFF), ' ', '\n', '\r').startsWith(HEADER)

    fun format(entries: List<WatchEntry>, names: DeviceNames, ignored: IgnoredDevices = IgnoredDevices()): String = buildString {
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
    }

    fun parse(text: String): BackupData? {
        if (!isBackup(text)) return null
        val entries = mutableListOf<WatchEntry>()
        val nameLines = StringBuilder()
        val ignoredLines = StringBuilder()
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
            }
        }
        return BackupData(entries, DeviceNames.parse(nameLines.toString()), IgnoredDevices.parse(ignoredLines.toString()))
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
        return RestorePlan(accepted, duplicates, invalid, data.names, data.ignored)
    }
}
