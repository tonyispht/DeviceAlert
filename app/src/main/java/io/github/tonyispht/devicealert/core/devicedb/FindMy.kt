package io.github.tonyispht.devicealert.core.devicedb

enum class FindMyKind { AIRTAG, CERTIFIED_ACCESSORY, HEADPHONES, OTHER_APPLE }

/**
 * Reads Apple's Find My (offline finding) packet: company 0x004C, type 0x12, length 0x19, then a status byte whose
 * bits 2 and 3 give the device category (published reverse-engineering, not an Apple document). A device only sends the
 * full packet when it is away from its owner, so seeing one means "separated". Best guess, not proof.
 */
object FindMy {
    private const val APPLE = 0x004C

    fun classify(manufacturerHex: Map<Int, String>): FindMyKind? {
        val hex = manufacturerHex[APPLE]?.lowercase() ?: return null
        if (hex.length < 6 || !hex.startsWith("1219")) return null
        val status = hex.substring(4, 6).toIntOrNull(16) ?: return null
        return when ((status shr 2) and 3) {
            1 -> FindMyKind.AIRTAG
            2 -> FindMyKind.CERTIFIED_ACCESSORY
            3 -> FindMyKind.HEADPHONES
            else -> FindMyKind.OTHER_APPLE
        }
    }

    /** Replaces the generic database guess with what the Find My status byte says. */
    fun refine(identity: DeviceIdentity, manufacturerHex: Map<Int, String>): DeviceIdentity {
        val kind = classify(manufacturerHex) ?: return identity
        val vendor = identity.vendor ?: "Apple, Inc."
        return when (kind) {
            FindMyKind.AIRTAG -> identity.copy(
                vendor = vendor, type = "Tracker tag", model = "AirTag (away from its owner)", confidence = Confidence.LIKELY,
                clues = identity.clues + "Find My packet: status bits say AirTag; the full key is sent only when away from its owner",
            )
            FindMyKind.CERTIFIED_ACCESSORY -> identity.copy(
                vendor = vendor, type = "Tracker tag", model = "Find My accessory (away from its owner)", confidence = Confidence.LIKELY,
                clues = identity.clues + "Find My packet: status bits say a certified third-party accessory, away from its owner",
            )
            FindMyKind.HEADPHONES -> identity.copy(
                vendor = vendor, type = "Headphones / earbuds", model = "AirPods or Beats (Find My, away from owner)", confidence = Confidence.LIKELY,
                clues = identity.clues + "Find My packet: status bits say headphones",
            )
            FindMyKind.OTHER_APPLE -> identity.copy(
                vendor = vendor, type = "Apple device", model = "Apple device sending Find My (iPhone, iPad, Mac...)", confidence = Confidence.LIKELY,
                clues = identity.clues + "Find My packet: status bits say an ordinary Apple device, not a tag",
            )
        }
    }
}
