package io.github.tonyispht.devicealert.core.signal

/**
 * Many phones, watches and trackers change their Bluetooth address every few minutes. A fingerprint built from what they
 * advertise (name, company ids, services) lets the app treat them as one device. It is a guess: two identical devices
 * share a fingerprint, so groups show a count.
 */
object Fingerprint {
    /** True for addresses whose top two bits are 00 or 01, the private (rotating) kinds. Static random (11) and public stay put. */
    fun looksRotating(address: String): Boolean {
        val first = address.take(2).toIntOrNull(16) ?: return false
        return first and 0x80 == 0
    }

    /** A stable key for a rotating device, or null when there is too little to go on or the address does not rotate. */
    fun of(address: String, name: String?, companyIds: Collection<Int>, serviceUuids: Collection<String>): String? {
        if (!looksRotating(address)) return null
        val n = name?.trim().orEmpty().lowercase()
        val cos = companyIds.sorted().joinToString(",") { "%04x".format(it) }
        val svc = serviceUuids.map { it.lowercase() }.sorted().joinToString(",")
        if (n.isEmpty() && cos.isEmpty() && svc.isEmpty()) return null
        return "fp:$n|$cos|$svc"
    }

    /**
     * The Guard's key. Trackers are followed by address: unrelated tags (and Apple devices) advertise alike, so a shared
     * fingerprint would make different ones look like one tag that came along. A separated tag keeps its address for hours.
     */
    fun guardKey(address: String, name: String?, companyIds: Collection<Int>, serviceUuids: Collection<String>, tracker: Boolean): String =
        if (tracker) address else key(address, name, companyIds, serviceUuids)

    /** The key to follow a device by: its fingerprint if it has one, else the address. */
    fun key(address: String, name: String?, companyIds: Collection<Int>, serviceUuids: Collection<String>): String =
        of(address, name, companyIds, serviceUuids) ?: address
}
