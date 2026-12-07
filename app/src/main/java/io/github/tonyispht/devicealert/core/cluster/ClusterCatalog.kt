package io.github.tonyispht.devicealert.core.cluster

import io.github.tonyispht.devicealert.core.VehicleKind
import io.github.tonyispht.devicealert.core.VehicleWifi
import io.github.tonyispht.devicealert.core.cluster.ClusterGroup.OUTINGS
import io.github.tonyispht.devicealert.core.cluster.ClusterGroup.PLACES
import io.github.tonyispht.devicealert.core.cluster.ClusterGroup.SAFETY

/**
 * Every cluster the app knows, in one place. Names and network names are the factory defaults of that kind of product;
 * owners can change them and anyone can copy them, so a match is a guess and never proof.
 */
object ClusterCatalog {

    // ---- Ways to match one signal ----

    private fun regex(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

    /** Bluetooth name or Wi-Fi network name. */
    private fun named(pattern: String): (ClusterSignal) -> Boolean {
        val r = regex(pattern)
        return { s -> s.name?.let { r.containsMatchIn(it) } == true }
    }

    private fun bleName(pattern: String): (ClusterSignal) -> Boolean {
        val m = named(pattern)
        return { it.radio == Radio.BLUETOOTH && m(it) }
    }

    private fun ssid(pattern: String): (ClusterSignal) -> Boolean {
        val m = named(pattern)
        return { it.radio == Radio.WIFI && m(it) }
    }

    private fun company(vararg ids: Int): (ClusterSignal) -> Boolean = { s -> ids.any { it in s.companyIds } }

    private fun service(vararg uuids: String): (ClusterSignal) -> Boolean = { s -> uuids.any { it in s.serviceUuids } }

    private fun vendor(pattern: String): (ClusterSignal) -> Boolean {
        val r = regex(pattern)
        return { s -> s.vendor?.let { r.containsMatchIn(it) } == true }
    }

    private fun type(pattern: String): (ClusterSignal) -> Boolean {
        val r = regex(pattern)
        return { s -> s.type?.let { r.containsMatchIn(it) } == true }
    }

    private fun any(vararg tests: (ClusterSignal) -> Boolean): (ClusterSignal) -> Boolean = { s -> tests.any { it(s) } }

    // ---- Evidence shared by several clusters ----

    /** Square, Clover, Verifone and Heartland company ids, plus the default names of common card readers. */
    private val payment = any(
        company(0x0AEB, 0x0721, 0x0200, 0x034F),
        named("square (reader|terminal|stand)|sumup|zettle|wisepad|wisepos|bbpos|stripe ?(reader|m2)|^pax[ _-]|verifone|ingenico|clover (flex|mini|go|station|solo|duo)"),
    )
    private val receiptPrinter = named("tm-(m|t|p)[0-9]|mpop|mc-print|tsp[0-9]{3}|^star (micronics|sm-)|receipt|rpp[0-9]|^mtp-[0-9]")
    private val officePrinter = ssid("^direct-.{0,6}(hp|epson|canon|brother)|^hp-print|officejet|laserjet|deskjet|^(brother|epson|canon)($|[-_ ])")
    private val zebra = any(company(0x01F1), named("^zebra|^zq[0-9]{3}|^zd[0-9]{3}"), vendor("zebra tech"))
    private val barcodeScanner = named("^socket |barcode|scanner|honeywell|datalogic|^netum|inateck|tera hw")
    private val heartRate = service("180d")
    private val bikeSensor = service("1816", "1818")
    private val victron = any(company(0x02E1), named("smartshunt|smartsolar|^victron|^bmv-"))
    private val computer = type("^(windows pc|computer)")

    // ---- The clusters ----

    private val safety = listOf(
        ClusterDef(
            "hacking", "Possible hacking kit", SAFETY,
            "Two or more of: Flipper Zero, Pwnagotchi, Marauder or Deauther, Wi-Fi Pineapple, radio sniffers. DIY boards add weight but never count on their own.",
            listOf(
                Clue("Flipper Zero", 3, anchor = true, match = any(bleName("^flipper"), service("3081", "3082", "3083"))),
                Clue("Pwnagotchi", 3, anchor = true, match = named("pwnagotchi")),
                Clue("Marauder or Deauther", 3, anchor = true, match = any(named("marauder|deauther"), ssid("^pwned$"))),
                Clue("Wi-Fi Pineapple", 3, anchor = true, match = ssid("^pineapple[_ -]")),
                Clue("Radio sniffer or Hak5 tool", 3, anchor = true, match = named("ubertooth|nrf sniffer|sniffle|btlejack|hak5|evil ?crow|o\\.mg")),
                Clue("ESP32 or other DIY board", 1, match = any(vendor("espressif|raspberry pi"), named("esp32|m5stick|cardputer"))),
            ),
            needPoints = 4, likelyPoints = 6,
        ),
        ClusterDef(
            "police", "Police or security nearby", SAFETY,
            "Axon body cameras and TASERs, holster sensors, other body cameras.",
            listOf(
                Clue("Holster sensor", 3, anchor = true, match = named("signal sidearm|signal vehicle")),
                Clue("Axon device", 3, anchor = true, match = any(vendor("axon enterprise"), bleName("^axon|taser"))),
                Clue("Body camera", 3, anchor = true, match = any(vendor("digital ally"), bleName("wolfcom|vievu|^bwc"))),
                Clue("Public safety radio", 1, match = vendor("motorola solutions|l3harris")),
            ),
            needPoints = 3, likelyPoints = 6, minClues = 1,
        ),
        ClusterDef(
            "surveillance", "Surveillance cameras", SAFETY,
            "Flock license plate camera names, or several security cameras close together.",
            listOf(
                Clue("Flock camera or battery", 4, anchor = true, match = any(ssid("^flock([-_][a-z0-9]+)?$|^flock camera"), bleName("^fs ext battery|^flock([-_ ]|$)"), vendor("flock (safety|group)"))),
                Clue("Several security cameras", 3, anchor = true, minDevices = 3, match = any(type("security camera|doorbell"), vendor("hikvision|dahua|reolink"))),
            ),
            needPoints = 3, likelyPoints = 4, minClues = 1,
        ),
        ClusterDef(
            "hidden_camera", "Camera setup network close by", SAFETY,
            "A very close Wi-Fi network of the kind cheap cameras make for setup. Worth a look in a rental or hotel room.",
            listOf(Clue("Camera setup network", 3, anchor = true, match = ssid("^(ip-?cam|ipc[-_]|hd-?cam|wifi[-_ ]?cam|mv[0-9]{6,}|accq|camhi|carecam|v380|yscam|lookcam)"))),
            needPoints = 3, likelyPoints = 3, minClues = 1, minRssi = -65, canBeLikely = false,
        ),
        ClusterDef(
            "skimmer", "Bare serial module close by", SAFETY,
            "A very close HC-03, HC-05, HC-06 or RNBT module, the kind found in some card skimmers. Also used in many hobby projects. These use Classic Bluetooth, so turn on the Classic check below.",
            listOf(Clue("Serial Bluetooth module", 3, anchor = true, match = bleName("^hc-?0[356]$|^rnbt"))),
            needPoints = 3, likelyPoints = 3, minClues = 1, minRssi = -65, canBeLikely = false,
        ),
    )

    private val places = listOf(
        ClusterDef(
            "retail", "Retail store", PLACES,
            "A card reader plus a receipt printer, barcode scanner, other printer or store beacons.",
            listOf(
                Clue("Card reader", 3, required = true, match = payment),
                Clue("Receipt printer", 2, match = receiptPrinter),
                Clue("Barcode scanner", 2, match = barcodeScanner),
                Clue("Label or office printer", 1, match = any(zebra, officePrinter)),
                Clue("Store beacons", 1, minDevices = 3, match = type("^beacon")),
            ),
            needPoints = 4, likelyPoints = 6,
        ),
        ClusterDef(
            "restaurant", "Restaurant or café", PLACES,
            "A card reader plus a kitchen printer or food thermometers.",
            listOf(
                Clue("Card reader", 3, required = true, match = payment),
                Clue("Kitchen printer", 2, anchor = true, match = named("tm-u2|^sp7[0-9]{2}|kitchen")),
                Clue("Food thermometer", 2, anchor = true, match = named("thermoworks|meater|igrill|ibbq|inkbird|thermopro|combustion")),
                Clue("Receipt printer", 1, match = receiptPrinter),
                Clue("Background music speaker", 1, match = vendor("sonos")),
            ),
            needPoints = 5, likelyPoints = 6,
        ),
        ClusterDef(
            "office", "Office", PLACES,
            "A printer plus several computers, meeting room gear or several headsets.",
            listOf(
                Clue("Printer", 2, required = true, match = officePrinter),
                Clue("Meeting room gear", 3, anchor = true, match = named("rally ?(bar|camera)|meetup|poly (studio|sync)|meeting owl|jabra speak|clickshare|^logi tap")),
                Clue("Several computers", 2, anchor = true, minDevices = 3, match = computer),
                Clue("Several headsets", 2, anchor = true, minDevices = 3, match = any(type("^headset"), vendor("jabra|gn audio|plantronics"))),
            ),
            needPoints = 4, likelyPoints = 6,
        ),
        ClusterDef(
            "warehouse", "Warehouse or stockroom", PLACES,
            "Zebra scanners or label printers plus barcode scanners or many asset tags.",
            listOf(
                Clue("Zebra gear", 3, anchor = true, match = zebra),
                Clue("Barcode scanner", 2, match = barcodeScanner),
                Clue("Many asset tags", 1, minDevices = 5, match = type("^beacon")),
            ),
            needPoints = 4, likelyPoints = 6,
        ),
        ClusterDef(
            "gym", "Gym", PLACES,
            "Connected exercise machines plus several heart rate straps or watches.",
            listOf(
                Clue("Exercise machine", 3, required = true, match = any(service("1826"), named("peloton|nordictrack|matrix fitness|technogym|life ?fitness|concept2|^pm5 "))),
                Clue("Heart rate straps", 2, minDevices = 2, match = heartRate),
                Clue("Several watches", 1, minDevices = 3, match = type("watch")),
            ),
            needPoints = 4, likelyPoints = 6,
        ),
        ClusterDef(
            "clinic", "Medical or dental clinic", PLACES,
            "Professional medical gear plus a clinic-style network name, printer or computers. Home health gadgets do not count.",
            listOf(
                Clue("Clinical equipment", 3, anchor = true, match = any(vendor("welch allyn|hillrom|nonin|mindray|midmark|dentsply|planmeca"), named("welch ?allyn|^nonin|midmark"))),
                Clue("Clinic network name", 3, anchor = true, match = ssid("dental|dentist|clinic|medical|pediatric|urgent ?care|chiropractic|veterinary")),
                Clue("Label or office printer", 1, match = any(zebra, officePrinter)),
                Clue("Several computers", 1, minDevices = 2, match = computer),
            ),
            needPoints = 4, likelyPoints = 6,
        ),
        ClusterDef(
            "hotel", "Hotel", PLACES,
            "Many smart locks plus a hotel network name or several TVs.",
            listOf(
                Clue("Many smart locks", 3, required = true, minDevices = 4, match = type("smart lock")),
                Clue("Hotel network name", 3, match = ssid("hotel|marriott|hilton|hyatt|holiday ?inn|hampton|motel|^inn |lodge|resort|bonvoy")),
                Clue("Several TVs", 1, minDevices = 3, match = any(named("\\btv\\b|bravia|vizio|^\\[tv\\]"), type("streaming"))),
            ),
            needPoints = 4, likelyPoints = 6,
        ),
        ClusterDef(
            "school", "School or classroom", PLACES,
            "Smart boards or projectors plus a school network name or many tablets.",
            listOf(
                Clue("Smart board or projector", 3, anchor = true, match = named("smart ?board|promethean|activpanel|newline|viewboard|projector")),
                Clue("School network name", 3, anchor = true, match = ssid("school|elementary|academy|university|college|classroom|eduroam|isd[-_ ]")),
                Clue("Many tablets or Chromebooks", 1, minDevices = 4, match = any(type("tablet"), named("chromebook|ipad"))),
            ),
            needPoints = 4, likelyPoints = 6,
        ),
        ClusterDef(
            "autoshop", "Car dealer or repair shop", PLACES,
            "Diagnostic tools and OBD adapters, often with many car hotspots.",
            listOf(
                Clue("Diagnostic scan tool", 3, anchor = true, match = named("maxi(vci|sys|com|check)|snap-?on|^launch[ _-]|x-?431|topdon|foxwell")),
                Clue("OBD adapter", 2, match = named("obd|vgate|vlink|veepeak|elm327")),
                Clue("Many car hotspots", 2, minDevices = 3, match = { s -> s.radio == Radio.WIFI && VehicleWifi.classify(s.name.orEmpty(), s.vendor)?.kind == VehicleKind.CAR }),
            ),
            needPoints = 4, likelyPoints = 6,
        ),
    )

    private val outings = listOf(
        ClusterDef(
            "drone", "Drone flying", OUTINGS,
            "A drone Remote ID broadcast, or drone and controller networks.",
            listOf(
                Clue("Remote ID broadcast", 4, anchor = true, match = any(service("fffa"), type("remote id"))),
                Clue("Drone or controller", 3, anchor = true, match = any(ssid("^(dji[ _-]|mavic|tello|anafi|bebop|autel|skydio|potensic|holy ?stone)"), bleName("^dji[ _-](mavic|mini|air|rc|fpv)|^tello"))),
            ),
            needPoints = 3, likelyPoints = 4, minClues = 1,
        ),
        ClusterDef(
            "shoot", "Film or content shoot", OUTINGS,
            "Two or more of: action cameras, wireless microphones, video lights, gimbals.",
            listOf(
                Clue("Wireless microphone", 3, anchor = true, match = named("dji mic|wireless go|^r[oø]de($|[ _-])|hollyland|lark ?(m|max)")),
                Clue("Action or video camera", 3, anchor = true, match = named("gopro|insta360|osmo (action|pocket)|^ilce-|^eos|blackmagic")),
                Clue("Video light", 2, match = named("aputure|amaran|godox|neewer|zhiyun molus")),
                Clue("Gimbal", 2, match = named("osmo mobile|dji rs|zhiyun|crane ?[0-9m]|hohem")),
            ),
            needPoints = 4, likelyPoints = 6,
        ),
        ClusterDef(
            "music", "Live music", OUTINGS,
            "Bluetooth MIDI, amps, instruments and PA speakers.",
            listOf(
                Clue("MIDI instrument", 3, anchor = true, match = any(service("03b80e5a-ede8-4b33-a751-6ce34ec4c700"), named("midi|wi-?di"))),
                Clue("Amp or instrument gear", 3, anchor = true, match = named("katana|^boss |positive grid|^spark (40|go|mini)|thr[0-9]{2}|fender|line ?6|helix|^roland|yamaha (thr|stage)")),
                Clue("PA speaker or mixer", 2, match = named("stagepas|eon ?(one|7)|qsc|bose (l1|s1)|ui(12|16|24)|^xr1[268]")),
            ),
            needPoints = 4, likelyPoints = 6,
        ),
        ClusterDef(
            "gaming", "Gaming meetup", OUTINGS,
            "A handheld console plus several controllers.",
            listOf(
                Clue("Handheld console", 3, anchor = true, match = named("steam deck|nintendo switch|rog ally|legion go")),
                Clue("Several controllers or consoles", 2, anchor = true, minDevices = 2, match = any(type("game console"), named("controller|joy-?con|dualsense|dualshock|xbox|8bitdo"))),
            ),
            needPoints = 4, likelyPoints = 5,
        ),
        ClusterDef(
            "riders", "Cyclists or runners", OUTINGS,
            "Bike speed or power sensors, running pods, heart rate straps.",
            listOf(
                Clue("Bike sensor", 3, anchor = true, match = bikeSensor),
                Clue("Running sensor", 3, anchor = true, match = service("1814")),
                Clue("Heart rate strap or watch", 2, match = any(heartRate, named("forerunner|edge [0-9]{3,4}|wahoo|kickr|elemnt"))),
            ),
            needPoints = 5, likelyPoints = 6,
        ),
        ClusterDef(
            "camp", "Campsite or RV", OUTINGS,
            "Portable power stations, RV battery monitors, camp fridges.",
            listOf(
                Clue("Portable power station", 3, anchor = true, match = named("ecoflow|bluetti|jackery|anker solix|^ac[0-9]{3}[0-9]{6,}|goal ?zero")),
                Clue("Battery or solar monitor", 2, match = any(victron, named("renogy|bt-th-|li ?time|redodo|battle born"))),
                Clue("Camp fridge", 3, anchor = true, match = named("alpicool|^a1-[0-9a-f]{6}|dometic|iceco|setpower")),
                Clue("RV sensors", 3, anchor = true, match = named("mopeka|lippert|onecontrol|hughes|power watchdog")),
            ),
            needPoints = 5, likelyPoints = 6,
        ),
        ClusterDef(
            "marina", "Marina or boats", OUTINGS,
            "Boat instruments and fish finders, often with battery monitors.",
            listOf(
                Clue("Boat electronics", 3, anchor = true, match = named("raymarine|lowrance|simrad|humminbird|garmin ?(echomap|striker)|^echomap|minn ?kota|deeper|fusion (stereo|ms-)")),
                Clue("Battery monitor", 2, match = victron),
            ),
            needPoints = 5, likelyPoints = 6,
        ),
        ClusterDef(
            "radio", "Radio hobbyists", OUTINGS,
            "Meshtastic nodes, handheld GPS units and programmable radios.",
            listOf(
                Clue("Meshtastic node", 3, anchor = true, match = any(service("6ba1b218-15a8-461f-9fa8-5dcae273eafd"), named("meshtastic"))),
                Clue("Ham or data radio", 3, anchor = true, match = named("vr-n76|uv-pro|th-d7[45]|mobilinkd|^btech|beartooth|gotenna")),
                Clue("Handheld GPS", 2, match = named("gpsmap|inreach|montana [0-9]|^etrex|zoleo")),
            ),
            needPoints = 5, likelyPoints = 6,
        ),
    )

    val all: List<ClusterDef> = safety + places + outings
}
