package io.github.tonyispht.devicealert.core.signal

/** One device as written to a shared file. Only made when the user taps Share. */
data class ExportRow(
    val address: String,
    val name: String?,
    val rssi: Int,
    val feet: Double,
    val txPower: Int?,
    val companyIds: List<Int>,
    val serviceUuids: List<String>,
    val firstSeenSecondsAgo: Long,
    val lastSeenSecondsAgo: Long,
)

object SightingExport {
    fun toJson(rows: List<ExportRow>, generatedAt: String): String {
        val sb = StringBuilder()
        sb.append("{\n  \"generated\": ").append(q(generatedAt)).append(",\n  \"devices\": [")
        rows.forEachIndexed { i, r ->
            if (i > 0) sb.append(',')
            sb.append("\n    {")
            sb.append("\"address\": ").append(q(r.address))
            sb.append(", \"name\": ").append(r.name?.let { q(it) } ?: "null")
            sb.append(", \"rssi_dbm\": ").append(r.rssi)
            sb.append(", \"distance_ft\": ").append("%.1f".format(java.util.Locale.US, r.feet))
            sb.append(", \"tx_power_dbm\": ").append(r.txPower?.toString() ?: "null")
            sb.append(", \"company_ids\": [").append(r.companyIds.joinToString(",") { q("%04x".format(it)) }).append(']')
            sb.append(", \"service_uuids\": [").append(r.serviceUuids.joinToString(",") { q(it) }).append(']')
            sb.append(", \"first_seen_s_ago\": ").append(r.firstSeenSecondsAgo)
            sb.append(", \"last_seen_s_ago\": ").append(r.lastSeenSecondsAgo)
            sb.append('}')
        }
        sb.append("\n  ]\n}\n")
        return sb.toString()
    }

    fun toCsv(rows: List<ExportRow>): String {
        val sb = StringBuilder("address,name,rssi_dbm,distance_ft,tx_power_dbm,company_ids,service_uuids,first_seen_s_ago,last_seen_s_ago\n")
        for (r in rows) {
            sb.append(
                listOf(
                    r.address, r.name.orEmpty(), r.rssi.toString(), "%.1f".format(java.util.Locale.US, r.feet), r.txPower?.toString().orEmpty(),
                    r.companyIds.joinToString(" ") { "%04x".format(it) }, r.serviceUuids.joinToString(" "),
                    r.firstSeenSecondsAgo.toString(), r.lastSeenSecondsAgo.toString(),
                ).joinToString(",") { csv(it) },
            ).append('\n')
        }
        return sb.toString()
    }

    private fun q(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n")
            c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t")
            c < ' ' -> sb.append("\\u%04x".format(c.code))
            else -> sb.append(c)
        }
        return sb.append('"').toString()
    }

    /** Quotes a CSV field, and stops a leading = + - @ from being read as a spreadsheet formula. */
    private fun csv(s: String): String {
        val safe = if (s.isNotEmpty() && s[0] in "=+-@" && s.toDoubleOrNull() == null) "'$s" else s
        return if (safe.any { it == ',' || it == '"' || it == '\n' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}
