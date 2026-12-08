package io.github.tonyispht.devicealert.core.devicedb

/**
 * Google Find Hub tags share service 0xFEAA with Eddystone beacons; only the first byte of the service data tells them
 * apart: 0x40 is a normal Find Hub frame, 0x41 one with unwanted tracking protection on (Google's Find Hub Network
 * Accessory Specification). Identification only gets service ids, so the scanners add a marker to that list.
 */
object FindHub {
    const val MARKER = "findhub"
    const val MARKER_SEPARATED = "findhub-away"

    /** Frame type, 20-byte identifier; a 32-byte identifier and a flags byte may make it longer. */
    private const val MIN_HEX_LENGTH = 42

    fun marker(serviceDataHex: Map<String, String>): String? {
        val hex = serviceDataHex.entries.firstOrNull { it.key.equals("feaa", ignoreCase = true) }?.value ?: return null
        if (hex.length < MIN_HEX_LENGTH) return null
        return when (hex.take(2)) {
            "40" -> MARKER
            "41" -> MARKER_SEPARATED
            else -> null
        }
    }

    /** Replaces the "Eddystone beacon" guess for a device that sent a Find Hub frame. */
    fun refine(identity: DeviceIdentity, serviceUuids: List<String>): DeviceIdentity {
        val separated = MARKER_SEPARATED in serviceUuids
        if (!separated && MARKER !in serviceUuids) return identity
        return identity.copy(
            type = "Tracker tag",
            model = if (separated) "Google Find Hub tag (away from its owner)" else "Google Find Hub tag or accessory",
            confidence = Confidence.LIKELY,
            clues = identity.clues + if (separated) "Find Hub frame with unwanted tracking protection on" else "Find Hub frame",
        )
    }
}
