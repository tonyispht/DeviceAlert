package io.github.tonyispht.devicealert.core

/** A rule that matches by what the device database says a device is: `TYPE:<title>` or `VENDOR:<vendor>`. */
data class DeviceRule(
    val byVendor: Boolean,
    val value: String,
    val companyId: Int? = null,
    val byCategory: Boolean = false,
    /** [COMPANY] (value is the 4-digit hex company id) or [UUID] (value is the service UUID); null for the database kinds. */
    val special: String? = null,
) {
    fun encode(): String = when (special) {
        COMPANY, UUID -> special + value
        else -> (if (byCategory) CATEGORY else if (byVendor) VENDOR else TYPE) + value + (companyId?.let { " #co=%04x".format(it) } ?: "")
    }

    companion object {
        const val TYPE = "TYPE:"
        const val VENDOR = "VENDOR:"
        const val CATEGORY = "CAT:"
        const val COMPANY = "COMPANY:"
        const val UUID = "UUID:"
        private val CO = Regex("\\s#co=([0-9a-fA-F]{4})$")

        fun parse(text: String): DeviceRule? {
            var t = text.trim()
            var company: Int? = null
            CO.find(t)?.let { m ->
                company = m.groupValues[1].toInt(16)
                t = t.substring(0, m.range.first).trim()
            }
            return when {
                t.startsWith(COMPANY, ignoreCase = true) -> t.substring(COMPANY.length).trim().removePrefix("0x").takeIf { it.length in 1..4 && it.all { c -> c.isDigit() || c.lowercaseChar() in 'a'..'f' } }
                    ?.let { hex -> DeviceRule(false, hex.padStart(4, '0').lowercase(), hex.toInt(16), special = COMPANY) }
                t.startsWith(UUID, ignoreCase = true) -> t.substring(UUID.length).trim().lowercase().takeIf { it.isNotEmpty() }?.let { DeviceRule(false, it, null, special = UUID) }
                t.startsWith(CATEGORY, ignoreCase = true) -> DeviceCategory.parse(t.substring(CATEGORY.length))?.let { DeviceRule(false, it.name, company, byCategory = true) }
                t.startsWith(TYPE, ignoreCase = true) -> t.substring(TYPE.length).trim().takeIf { it.isNotEmpty() }?.let { DeviceRule(false, it, company) }
                t.startsWith(VENDOR, ignoreCase = true) -> t.substring(VENDOR.length).trim().takeIf { it.isNotEmpty() }?.let { DeviceRule(true, it, company) }
                else -> null
            }
        }
    }
}
