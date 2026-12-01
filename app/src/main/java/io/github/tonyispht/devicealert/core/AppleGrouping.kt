package io.github.tonyispht.devicealert.core

import io.github.tonyispht.devicealert.scan.NearbyDevice

/**
 * Guesses which rows are the same Apple device. One phone advertises several kinds of packet
 * (Nearby Info, Find My, ...), each from its own rotating random address, so they show as separate rows.
 * Rows are linked only when they are Apple with a random address, were seen together, are strong enough to be
 * reliable, have about the same signal, and are different kinds. This is a guess, never proof.
 */
object AppleGrouping {
    const val APPLE_COMPANY_ID = 0x004C
    const val MAX_RSSI_SPREAD = 4
    const val MIN_RSSI = -85
    const val MAX_SEEN_GAP_MILLIS = 4_000L

    fun isRandomAddress(address: String): Boolean =
        address.take(2).toIntOrNull(16)?.let { it and 0x03 != 0 } ?: false

    fun isCandidate(d: NearbyDevice): Boolean =
        d.manufacturerHex.containsKey(APPLE_COMPANY_ID) && d.rssi >= MIN_RSSI && isRandomAddress(d.address)

    /** Strongest row first becomes the anchor and absorbs at most one row of each other kind. Returns anchor address to linked rows. */
    /** Rows already linked stay linked under these looser limits, so a row does not flicker when its signal wobbles. */
    const val KEEP_RSSI_SPREAD = 9
    const val KEEP_MIN_RSSI = -92
    const val KEEP_SEEN_GAP_MILLIS = 12_000L

    /**
     * [previous] is the last result as anchor address to linked addresses. Those links are kept while they still
     * hold under the looser limits, with the same anchor.
     */
    fun group(
        devices: List<NearbyDevice>,
        kind: (NearbyDevice) -> String?,
        previous: Map<String, List<String>> = emptyMap(),
    ): Map<String, List<NearbyDevice>> {
        val result = LinkedHashMap<String, List<NearbyDevice>>()
        val used = HashSet<String>()
        val byAddress = devices.associateBy { it.address }
        for ((anchorAddress, memberAddresses) in previous) {
            val anchor = byAddress[anchorAddress] ?: continue
            if (anchorAddress in used || kind(anchor) == null || !anchor.manufacturerHex.containsKey(APPLE_COMPANY_ID) || anchor.rssi < KEEP_MIN_RSSI) continue
            val kinds = mutableSetOf(kind(anchor))
            val kept = mutableListOf<NearbyDevice>()
            for (addr in memberAddresses) {
                val d = byAddress[addr] ?: continue
                val k = kind(d)
                if (addr in used || k == null || k in kinds || d.rssi < KEEP_MIN_RSSI) continue
                if (Math.abs(anchor.rssi - d.rssi) > KEEP_RSSI_SPREAD) continue
                if (Math.abs(anchor.lastSeenMillis - d.lastSeenMillis) > KEEP_SEEN_GAP_MILLIS) continue
                kinds += k
                kept += d
            }
            if (kept.isNotEmpty()) {
                result[anchorAddress] = kept
                used += anchorAddress
                kept.forEach { used += it.address }
            }
        }
        val pool = devices.filter { it.address !in used && isCandidate(it) && kind(it) != null }.sortedByDescending { it.rssi }.toMutableList()
        while (pool.isNotEmpty()) {
            val anchor = pool.removeAt(0)
            val kinds = mutableSetOf(kind(anchor))
            val linked = mutableListOf<NearbyDevice>()
            val it = pool.iterator()
            while (it.hasNext()) {
                val d = it.next()
                val k = kind(d)
                if (anchor.rssi - d.rssi <= MAX_RSSI_SPREAD &&
                    Math.abs(anchor.lastSeenMillis - d.lastSeenMillis) <= MAX_SEEN_GAP_MILLIS &&
                    k !in kinds
                ) {
                    kinds += k
                    linked += d
                    it.remove()
                }
            }
            if (linked.isNotEmpty()) result[anchor.address] = linked
        }
        return result
    }
}
