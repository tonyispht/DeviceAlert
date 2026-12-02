package io.github.tonyispht.devicealert.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** One day of sightings for one device, as stored and as saved in a backup. */
data class CollectionDay(val address: String, val day: Long, val sightings: Int, val maxRssi: Int)

/** Collection part of the backup file: tab-separated lines starting with "C" (a device) or "D" (a day of sightings). */
object CollectionBackup {
    const val MAX_ROWS = 100_000
    const val MAX_DAY_ROWS = 600_000

    private fun tidy(s: String?, max: Int): String = s.orEmpty().replace(Regex("[\\t\\r\\n]+"), " ").trim().take(max)

    fun formatDevice(r: CollectionRecord): String = listOf(
        "C", r.address, tidy(r.name, 80), tidy(r.readName, 80), tidy(r.model, 80), tidy(r.title, 80), tidy(r.vendor, 80), tidy(r.type, 80),
        r.addressKind, r.firstSeenMillis, r.lastSeenMillis, r.minRssi, r.maxRssi, r.visits, r.daysSeen, r.sightings, r.peakAtOnce,
        tidy(r.clueMfr, 200), tidy(r.clueServices, 200), tidy(r.notes, 500), if (r.favorite) "1" else "0",
    ).joinToString("\t")

    fun formatDay(d: CollectionDay): String = listOf("D", d.address, d.day, d.sightings, d.maxRssi).joinToString("\t")

    private fun valid(address: String) = CollectionGroups.isGroup(address) && address.length in 8..60 || MacAddress.normalize(address) != null

    /** Returns the device, or null if the line is damaged. Backup files are not trusted: every field is checked. */
    fun parseDevice(p: List<String>): CollectionRecord? {
        if (p.size < 21 || p[0] != "C") return null
        val address = if (CollectionGroups.isGroup(p[1])) p[1] else MacAddress.normalize(p[1]) ?: return null
        if (!valid(address)) return null
        val first = p[9].toLongOrNull()?.takeIf { it > 0 } ?: return null
        val last = p[10].toLongOrNull()?.takeIf { it >= first } ?: return null
        val minRssi = p[11].toIntOrNull()?.takeIf { it in -127..20 } ?: return null
        val maxRssi = p[12].toIntOrNull()?.takeIf { it in -127..20 } ?: return null
        fun nz(i: Int) = p[i].toIntOrNull()?.coerceIn(0, 100_000_000) ?: 0
        fun text(i: Int, max: Int) = tidy(p[i], max).takeIf { it.isNotEmpty() }
        val type = text(7, 80)
        return CollectionRecord(
            address = address,
            name = text(2, 80), readName = text(3, 80), model = text(4, 80), title = text(5, 80), vendor = text(6, 80), type = type,
            category = DeviceCategory.of(type)?.name,
            addressKind = p[8].takeIf { it == "PUBLIC" || it == "RANDOM" } ?: "UNKNOWN",
            firstSeenMillis = first, lastSeenMillis = last, minRssi = minOf(minRssi, maxRssi), maxRssi = maxOf(minRssi, maxRssi),
            visits = nz(13).coerceAtLeast(1), daysSeen = nz(14).coerceAtLeast(1), sightings = nz(15), peakAtOnce = nz(16),
            clueMfr = text(17, 200), clueServices = text(18, 200), notes = text(19, 500), favorite = p[20] == "1",
        )
    }

    fun parseDay(p: List<String>): CollectionDay? {
        if (p.size < 5 || p[0] != "D") return null
        val address = if (CollectionGroups.isGroup(p[1])) p[1] else MacAddress.normalize(p[1]) ?: return null
        val day = p[2].toLongOrNull()?.takeIf { it in 0..200_000 } ?: return null
        val sightings = p[3].toIntOrNull()?.coerceIn(0, 100_000_000) ?: return null
        val rssi = p[4].toIntOrNull()?.takeIf { it in -127..20 } ?: return null
        return CollectionDay(address, day, sightings, rssi)
    }

    /**
     * Combines a device from a backup with the one already on this phone. Counts and times take the larger or wider
     * value instead of adding, so restoring the same backup twice changes nothing. Your notes and favorite flag on
     * this phone win; an empty note is filled from the backup.
     */
    fun merge(existing: CollectionRecord?, incoming: CollectionRecord): CollectionRecord {
        if (existing == null) return incoming
        return existing.copy(
            name = existing.name ?: incoming.name,
            readName = existing.readName ?: incoming.readName,
            model = existing.model ?: incoming.model,
            title = existing.title ?: incoming.title,
            vendor = existing.vendor ?: incoming.vendor,
            type = existing.type ?: incoming.type,
            category = existing.category ?: incoming.category,
            addressKind = if (existing.addressKind == "UNKNOWN") incoming.addressKind else existing.addressKind,
            firstSeenMillis = minOf(existing.firstSeenMillis, incoming.firstSeenMillis),
            lastSeenMillis = maxOf(existing.lastSeenMillis, incoming.lastSeenMillis),
            minRssi = minOf(existing.minRssi, incoming.minRssi),
            maxRssi = maxOf(existing.maxRssi, incoming.maxRssi),
            visits = maxOf(existing.visits, incoming.visits),
            daysSeen = maxOf(existing.daysSeen, incoming.daysSeen),
            sightings = maxOf(existing.sightings, incoming.sightings),
            peakAtOnce = maxOf(existing.peakAtOnce, incoming.peakAtOnce),
            clueMfr = existing.clueMfr ?: incoming.clueMfr,
            clueServices = existing.clueServices ?: incoming.clueServices,
            notes = existing.notes ?: incoming.notes,
            favorite = existing.favorite || incoming.favorite,
        )
    }
}

/** The collection as a spreadsheet file (RFC 4180, UTF-8). Everything is exported as it is on the phone, including addresses. */
object CollectionCsv {
    val HEADER = listOf(
        "address", "your_name", "advertised_name", "name_read_from_device", "model_number", "identified_as", "type", "vendor",
        "category", "address_kind", "rotating_group", "first_seen", "last_seen", "days_seen", "sightings", "visits",
        "strongest_dbm", "favorite", "notes",
    )

    /**
     * A text cell. Device names come from whatever is broadcasting nearby, so a name that starts with = + - @ or a
     * control character would run as a formula in a spreadsheet; those get a leading apostrophe.
     */
    fun cell(s: String?): String {
        if (s.isNullOrEmpty()) return ""
        var t = s.replace("\u0000", "")
        if (t.first() in "=+-@\t\r") t = "'$t"
        return if (t.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + t.replace("\"", "\"\"") + "\"" else t
    }

    private val timeFormat = DateTimeFormatter.ISO_OFFSET_DATE_TIME

    private fun time(millis: Long, zone: ZoneId) = Instant.ofEpochMilli(millis).atZone(zone).toOffsetDateTime().truncatedTo(ChronoUnit.SECONDS).format(timeFormat)

    fun format(records: List<CollectionRecord>, yourName: (CollectionRecord) -> String?, zone: ZoneId): String = buildString {
        append(HEADER.joinToString(",")).append("\r\n")
        for (r in records) {
            val category = DeviceCategory.entries.firstOrNull { it.name == r.category }?.label
            append(
                listOf(
                    cell(if (r.isGroup) "" else r.address), cell(yourName(r)), cell(r.name), cell(r.readName), cell(r.model), cell(r.title), cell(r.type), cell(r.vendor),
                    cell(category), cell(r.addressKind.lowercase()), if (r.isGroup) "yes" else "no",
                    time(r.firstSeenMillis, zone), time(r.lastSeenMillis, zone),
                    r.daysSeen.toString(), r.sightings.toString(), r.visits.toString(), r.maxRssi.toString(),
                    if (r.favorite) "yes" else "no", cell(r.notes),
                ).joinToString(","),
            ).append("\r\n")
        }
    }
}
