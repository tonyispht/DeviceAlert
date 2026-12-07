package io.github.tonyispht.devicealert.core

/**
 * Recognizes Wi-Fi networks that probably belong to a vehicle: built-in car hotspots and head units, dash cams,
 * wireless CarPlay / Android Auto adapters and plug-in car hotspots.
 *
 * Two clues are used, both offline:
 * - the network name (SSID), compared with the default names that car makers and accessory makers ship;
 * - the vendor registered for the access point's hardware address (BSSID), from the bundled IEEE registry.
 *
 * Names can be changed by the owner and anyone can name a network "Tesla", so a match is a guess, never proof.
 */
enum class VehicleKind(val label: String) {
    CAR("Car hotspot"),
    HEAD_UNIT("Car stereo / head unit"),
    DASHCAM("Dash cam"),
    PHONE_ADAPTER("CarPlay / Android Auto adapter"),
    PLUG_IN_HOTSPOT("Plug-in car hotspot"),
    DRONE("Drone"),
    ACTION_CAM("Action camera"),
}

enum class VehicleConfidence(val label: String) {
    /** Name and hardware vendor agree. */
    STRONG("Strong"),
    /** A maker's default network name, or a vendor that only makes vehicle hardware. */
    LIKELY("Likely"),
    /** A generic word such as "car" in the name, or a vendor that also makes other things. */
    POSSIBLE("Possible"),
}

data class VehicleMatch(
    /** Make or brand, or null when only the kind is known. */
    val make: String?,
    val kind: VehicleKind,
    val confidence: VehicleConfidence,
    /** Plain-language reason shown to the user. */
    val reason: String,
)

object VehicleWifi {

    private class NameRule(pattern: String, val make: String?, val kind: VehicleKind, val confidence: VehicleConfidence) {
        val regex = Regex(pattern, RegexOption.IGNORE_CASE)
    }

    /** [exact] compares the whole vendor name, for names too short to search for inside others. */
    private class VendorRule(
        val fragment: String, val make: String?, val kind: VehicleKind, val confidence: VehicleConfidence, val exact: Boolean = false,
    ) {
        fun matches(vendor: String) = if (exact) vendor == fragment else vendor.contains(fragment)
    }

    private fun car(pattern: String, make: String, c: VehicleConfidence = VehicleConfidence.LIKELY) =
        NameRule(pattern, make, VehicleKind.CAR, c)

    // Word boundary that also treats "_" and digits as separators, since default names look like "Audi_MMI_1234".
    private const val B = "(?![a-z])"

    /** First match wins, so the more specific rules come first. */
    private val nameRules: List<NameRule> = listOf(
        // Drones and action cameras make their own network for the phone app.
        NameRule("^(dji[ _-]|mavic|phantom ?[0-9]|tello[ _-]|bebop|anafi|autel|skydio|potensic|holy ?stone|hubsan|syma|eachine|fimi)", null, VehicleKind.DRONE, VehicleConfidence.LIKELY),
        NameRule("^(gopro|hero ?[0-9]|insta360|sjcam|akaso|yi[ _-]?(action|4k)|osmo)", null, VehicleKind.ACTION_CAM, VehicleConfidence.LIKELY),
        // Wireless CarPlay / Android Auto adapters and the head units that pair with them.
        NameRule("^(autokit|carlinkit|cpc200|ottocast|otto ?aibox|aawireless|aa ?wireless|carbridge)", null, VehicleKind.PHONE_ADAPTER, VehicleConfidence.LIKELY),
        NameRule("car ?play|android ?auto", null, VehicleKind.PHONE_ADAPTER, VehicleConfidence.LIKELY),
        // Dash cams. Most create their own network for the phone app.
        NameRule("^(viofo|70mai|blackvue|thinkware|nextbase|vantrue|redtiger|azdome|wolfbox|miofive|ddpai|street ?guardian|rexing|kingslim|chortau)", null, VehicleKind.DASHCAM, VehicleConfidence.LIKELY),
        NameRule("^garmin ?dash|dash ?cam|dashcam", null, VehicleKind.DASHCAM, VehicleConfidence.LIKELY),
        // Plug-in (OBD-II) and carrier car hotspots.
        NameRule("^(verizon ?)?hum(x)?$B|^syncup ?drive|^harman ?spark|^spark ?(drive|car)", null, VehicleKind.PLUG_IN_HOTSPOT, VehicleConfidence.LIKELY),
        // Built-in hotspots and head units, by maker. Default names such as "Audi_MMI_1234", "VW WLAN 1234",
        // "MB Hotspot 12345" and GM's "WiFi Hotspot 1A2B".
        car("^tesla$B", "Tesla"),
        car("^wi-?fi hotspot [0-9a-f]{4}$", "GM (Chevrolet, GMC, Buick, Cadillac)"),
        car("^(chevy|chevrolet)$B", "Chevrolet"),
        car("^gmc$B", "GMC"),
        car("^buick$B", "Buick"),
        car("^cadillac$B", "Cadillac"),
        car("^onstar", "GM (OnStar)"),
        car("^fordpass|^ford$B", "Ford"),
        car("^lincoln$B", "Lincoln"),
        car("^audi[ _-]?(mmi|wlan|connect|hotspot)|^audi$B", "Audi"),
        car("^vw[ _-]?wlan|^volkswagen$B|^vw[ _-]", "Volkswagen"),
        car("^(skoda|škoda)$B", "Škoda"),
        car("^(seat|cupra)[ _-]", "SEAT / Cupra"),
        car("^porsche$B|^pcm[ _-]?[0-9]", "Porsche"),
        car("^(my ?)?bmw$B", "BMW"),
        car("^mini[ _-]?[0-9]{4,}", "MINI"),
        car("^mb[ _-]?(hotspot|wlan|wi-?fi)|^mercedes|^mbux", "Mercedes-Benz"),
        car("^(toyota|lexus)$B", "Toyota / Lexus"),
        car("^(honda|hondalink|acura)$B", "Honda / Acura"),
        car("^(nissan|infiniti)$B", "Nissan / Infiniti"),
        car("^(hyundai|kia)$B", "Hyundai / Kia"),
        car("^genesis[ _-]?(connect|hotspot|wi-?fi|[0-9])", "Genesis"),
        car("^subaru$B", "Subaru"),
        car("^mazda$B", "Mazda"),
        car("^mitsubishi[ _-]?(motors|connect)", "Mitsubishi"),
        car("^(volvo|polestar)$B", "Volvo / Polestar"),
        car("^uconnect|^(jeep|chrysler|dodge|fiat)$B|^ram[ _-]?(1500|2500|3500|promaster)", "Stellantis (Jeep, Ram, Dodge, Chrysler)"),
        car("^alfa[ _-]?romeo", "Alfa Romeo"),
        car("^(land ?rover|range ?rover|jaguar|jlr|incontrol)$B", "Jaguar Land Rover"),
        car("^(rivian|lucid|byd|xpeng|zeekr|lynk|nio)$B", "EV maker"),
        car("^(renault|peugeot|citroen|citroën|opel|vauxhall|ds ?automobiles)$B|^r[ _-]?link", "Renault / Stellantis Europe"),
        // Aftermarket head units that offer a network for phone mirroring.
        NameRule("^(pioneer|kenwood|alpine|jvc|sony ?xav|teyes|atoto|joying|dasaita)$B", null, VehicleKind.HEAD_UNIT, VehicleConfidence.POSSIBLE),
        // Generic words. Only a hint.
        NameRule("(?<![a-z])car[ _-]?(wi-?fi|hotspot|net)$B|(?<![a-z])in-?car$B|(?<![a-z])my[ _-]?car$B|vehicle|^truck$B|[ _-]truck$", null, VehicleKind.CAR, VehicleConfidence.POSSIBLE),
    )

    /** Fragments of IEEE vendor names. Matched case-insensitively against the vendor of the BSSID. */
    private val vendorRules: List<VendorRule> = listOf(
        VendorRule("tesla inc", "Tesla", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("tesla,inc", "Tesla", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("general motors", "GM", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("ford motor", "Ford", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("audi ag", "Audi", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("volkswagen", "Volkswagen", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("porsche", "Porsche", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("bmw ag", "BMW", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("mercedes-benz", "Mercedes-Benz", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("daimler", "Mercedes-Benz / Daimler", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("honda motor", "Honda", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("sony honda mobility", "Afeela", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("woven by toyota", "Toyota", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("toyota", "Toyota", VehicleKind.CAR, VehicleConfidence.POSSIBLE),
        VendorRule("rivian", "Rivian", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("lucid motors", "Lucid", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("polestar", "Polestar", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("hyundai autoever", "Hyundai / Kia", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("hyundai mnsoft", "Hyundai / Kia", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("hyundai kefico", "Hyundai / Kia", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("jaguar land rover", "Jaguar Land Rover", VehicleKind.CAR, VehicleConfidence.LIKELY),
        VendorRule("fca", "Stellantis", VehicleKind.CAR, VehicleConfidence.LIKELY, exact = true),
        VendorRule("stellantis", "Stellantis", VehicleKind.CAR, VehicleConfidence.LIKELY),
        // Suppliers of car infotainment and telematics units. Their radios end up in many makes.
        VendorRule("harman/becker automotive", null, VehicleKind.HEAD_UNIT, VehicleConfidence.LIKELY),
        VendorRule("continental automotive", null, VehicleKind.HEAD_UNIT, VehicleConfidence.LIKELY),
        VendorRule("panasonic automotive", null, VehicleKind.HEAD_UNIT, VehicleConfidence.LIKELY),
        VendorRule("bosch car multimedia", null, VehicleKind.HEAD_UNIT, VehicleConfidence.LIKELY),
        VendorRule("visteon", null, VehicleKind.HEAD_UNIT, VehicleConfidence.LIKELY),
        VendorRule("aptiv services", null, VehicleKind.HEAD_UNIT, VehicleConfidence.LIKELY),
        VendorRule("magneti marelli", null, VehicleKind.HEAD_UNIT, VehicleConfidence.LIKELY),
        VendorRule("denso corporation", null, VehicleKind.HEAD_UNIT, VehicleConfidence.POSSIBLE),
        VendorRule("denso co.", null, VehicleKind.HEAD_UNIT, VehicleConfidence.POSSIBLE),
        VendorRule("denso manufacturing", null, VehicleKind.HEAD_UNIT, VehicleConfidence.POSSIBLE),
        VendorRule("alps alpine", null, VehicleKind.HEAD_UNIT, VehicleConfidence.POSSIBLE),
        VendorRule("alpsalpine", null, VehicleKind.HEAD_UNIT, VehicleConfidence.POSSIBLE),
        VendorRule("lg innotek", null, VehicleKind.HEAD_UNIT, VehicleConfidence.POSSIBLE),
        // Dash cam makers.
        VendorRule("pittasoft", "BlackVue", VehicleKind.DASHCAM, VehicleConfidence.LIKELY),
        VendorRule("thinkware", "Thinkware", VehicleKind.DASHCAM, VehicleConfidence.LIKELY),
        VendorRule("70mai", "70mai", VehicleKind.DASHCAM, VehicleConfidence.LIKELY),
    )

    /**
     * Returns a vehicle match for a network, or null if nothing points to a vehicle.
     * [ssid] may be empty for a hidden network; [vendor] is the registered vendor of the BSSID, if known.
     */
    fun classify(ssid: String, vendor: String?): VehicleMatch? {
        val name = ssid.trim()
        val byName = if (name.isEmpty()) null else nameRules.firstOrNull { it.regex.containsMatchIn(name) }
        val v = vendor?.lowercase()
        val byVendor = v?.let { vv -> vendorRules.firstOrNull { it.matches(vv.trim()) } }

        if (byName == null && byVendor == null) return null
        if (byName != null && byVendor != null) {
            // Both clues agree there is a vehicle. A name rule with a make is the more specific one.
            val make = byName.make ?: byVendor.make
            val kind = if (byName.make != null || byVendor.make == null) byName.kind else byVendor.kind
            return VehicleMatch(make, kind, VehicleConfidence.STRONG, "Name looks like a vehicle network and the hardware is registered to $vendor")
        }
        if (byName != null) {
            return VehicleMatch(byName.make, byName.kind, byName.confidence, nameReason(byName))
        }
        byVendor!!
        return VehicleMatch(byVendor.make, byVendor.kind, byVendor.confidence, "Hardware registered to $vendor")
    }

    private fun nameReason(rule: NameRule): String = when {
        rule.make != null -> "Name matches the default network name used by ${rule.make}"
        rule.confidence == VehicleConfidence.POSSIBLE -> "Name suggests a vehicle"
        else -> "Name matches a known ${rule.kind.label.lowercase()}"
    }

    /** Device type recorded in the collection for vehicle Wi-Fi networks. Groups as the Vehicles category. */
    const val COLLECTION_TYPE = "Vehicle Wi-Fi"

    /** Short title for a match, such as "Audi · Car hotspot" or "Dash cam". */
    fun title(match: VehicleMatch): String = listOfNotNull(match.make, match.kind.label).joinToString(" · ")

    /** Wi-Fi band from the channel's centre frequency in MHz. */
    fun band(frequencyMhz: Int): String = when (frequencyMhz) {
        in 2_400..2_500 -> "2.4 GHz"
        in 4_900..5_900 -> "5 GHz"
        in 5_925..7_125 -> "6 GHz"
        else -> if (frequencyMhz > 0) "$frequencyMhz MHz" else "?"
    }
}

/** One access point heard in a Wi-Fi scan. */
data class WifiSighting(
    val bssid: String,
    /** Network name; empty for a hidden network. */
    val ssid: String,
    val rssi: Int,
    val frequencyMhz: Int,
    /** How old the reading was when handed over; Android also returns results from earlier scans. */
    val ageMillis: Long = 0L,
)

/** An access point in the list, with what is known about it. */
data class WifiNetwork(
    val bssid: String,
    val ssid: String,
    val rssi: Int,
    val bestRssi: Int,
    val frequencyMhz: Int,
    val vendor: String?,
    val match: VehicleMatch?,
    val firstSeenMillis: Long,
    val lastSeenMillis: Long,
)

/**
 * Keeps the networks heard in recent scans, keyed by BSSID, and drops those not heard for [forgetAfterMillis].
 * Not thread-safe; call from one thread.
 */
class WifiNetworkBook(
    private val clock: Clock,
    private val vendorOf: (String) -> String?,
    private val forgetAfterMillis: Long = DEFAULT_FORGET_MILLIS,
) {
    private val networks = LinkedHashMap<String, WifiNetwork>()

    /** Adds one scan's results and returns the current list, vehicles first, then by signal. */
    fun update(sightings: List<WifiSighting>): List<WifiNetwork> {
        val now = clock.nowMillis()
        for (s in sightings) {
            val key = MacAddress.normalize(s.bssid) ?: continue
            val old = networks[key]
            val ssid = s.ssid.ifEmpty { old?.ssid.orEmpty() }
            val vendor = if (old != null) old.vendor else vendorOf(key)
            val match = if (old != null && old.ssid == ssid) old.match else VehicleWifi.classify(ssid, vendor)
            networks[key] = WifiNetwork(
                bssid = key,
                ssid = ssid,
                rssi = s.rssi,
                bestRssi = maxOf(s.rssi, old?.bestRssi ?: s.rssi),
                frequencyMhz = s.frequencyMhz,
                vendor = vendor,
                match = match,
                firstSeenMillis = old?.firstSeenMillis ?: now,
                lastSeenMillis = now,
            )
        }
        return current()
    }

    fun current(): List<WifiNetwork> {
        val now = clock.nowMillis()
        networks.values.removeAll { now - it.lastSeenMillis > forgetAfterMillis }
        return networks.values.sortedWith(
            compareBy<WifiNetwork> { it.match == null }
                .thenBy { it.match?.confidence?.ordinal ?: Int.MAX_VALUE }
                .thenByDescending { it.rssi },
        )
    }

    fun clear() = networks.clear()

    companion object {
        const val DEFAULT_FORGET_MILLIS = 3 * 60_000L
    }
}

