package io.github.tonyispht.devicealert.core

/** Broad groups of device types, for filtering the Nearby list and for "watch this whole category" rules. */
enum class DeviceCategory(val label: String) {
    TRACKERS("Trackers"),
    AUDIO("Audio"),
    WEARABLES("Watches and fitness"),
    PHONES_COMPUTERS("Phones and computers"),
    CAMERAS("Cameras and drones"),
    GAMING("Gaming"),
    SMART_HOME("Smart home"),
    VEHICLES("Vehicles"),
    SENSORS("Sensors and beacons"),
    SECURITY("Security and tactical"),
    NETWORK("Network and modules"),
    OTHER("Other");

    companion object {
        /** Groups the device database's type text (for example "Headphones / earbuds") into a category. */
        fun of(type: String?): DeviceCategory? {
            val t = type?.lowercase()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            fun has(vararg words: String) = words.any { t.contains(it) }
            return when {
                has("body camera", "taser", "public safety", "security", "hacking", "tactical", "weapon", "doorbell", "remote id", "smart lock") -> SECURITY
                has("tracker tag") -> TRACKERS
                has("headphone", "earbud", "headset", "speaker", "microphone") -> AUDIO
                has("fitness", "watch", "health sensor") -> WEARABLES
                has("camera", "drone", "doorbell") -> CAMERAS
                has("game", "console", "controller") -> GAMING
                has("phone", "tablet", "computer", "pc", "apple device", "mouse", "keyboard", "input device", "windows") -> PHONES_COMPUTERS
                has("light", "thermostat", "smart device", "streaming") -> SMART_HOME
                has("vehicle") -> VEHICLES
                has("sensor", "beacon") -> SENSORS
                has("router", "modem", "iot", "embedded") -> NETWORK
                else -> OTHER
            }
        }

        fun parse(name: String): DeviceCategory? = entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
    }
}
