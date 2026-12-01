package io.github.tonyispht.devicealert.core

/** A rule that matches by what the device database says a device is: `TYPE:<title>` or `VENDOR:<vendor>`. */
data class DeviceRule(val byVendor: Boolean, val value: String) {
    fun encode(): String = (if (byVendor) VENDOR else TYPE) + value

    companion object {
        const val TYPE = "TYPE:"
        const val VENDOR = "VENDOR:"

        fun parse(text: String): DeviceRule? {
            val t = text.trim()
            return when {
                t.startsWith(TYPE, ignoreCase = true) -> t.substring(TYPE.length).trim().takeIf { it.isNotEmpty() }?.let { DeviceRule(false, it) }
                t.startsWith(VENDOR, ignoreCase = true) -> t.substring(VENDOR.length).trim().takeIf { it.isNotEmpty() }?.let { DeviceRule(true, it) }
                else -> null
            }
        }
    }
}
