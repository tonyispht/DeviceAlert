package io.github.tonyispht.devicealert.core.devicedb

/** One decoded value from an advertisement, for example "Temperature" / "21.4 °C". */
data class Reading(val label: String, val value: String)

/**
 * Reads the values some devices broadcast openly in their advertisements: weather sensors, beacons and AirPods
 * battery. Pure functions on hex strings (manufacturer data is the part after the company id; service data is the part
 * after the UUID). These layouts come from public documentation and community reverse engineering, so a decoded value is
 * a best guess until checked against the device's own display.
 */
object AdvDecoder {
    private const val APPLE = 0x004C
    private const val GOVEE = 0xEC88
    private const val RUUVI = 0x0499

    fun decode(manufacturerHex: Map<Int, String>, serviceDataHex: Map<String, String>, name: String? = null): List<Reading> {
        val out = ArrayList<Reading>()
        out += inkbird(manufacturerHex, name)
        out += thermoPro(manufacturerHex, name)
        manufacturerHex[GOVEE]?.let { out += govee(bytes(it)) }
        manufacturerHex[RUUVI]?.let { out += ruuvi(bytes(it)) }
        manufacturerHex[APPLE]?.let { out += apple(bytes(it)) }
        for ((uuid, hex) in serviceDataHex) {
            val b = bytes(hex)
            when (uuid.lowercase()) {
                "fd3d", "0d00" -> out += switchBot(b)
                "181a" -> out += atc(b)
                "feaa" -> out += eddystone(b)
                "fffa" -> out += remoteId(b)
                "fcd2" -> out += bthome(b)
                "fff6" -> out += matter(b)
                "fdcd" -> out += qingping(b)
            }
        }
        return out
    }

    /** A short line for list rows: temperature, humidity, pressure and battery first. */
    fun summary(readings: List<Reading>): String? {
        val order = listOf("Temperature", "Humidity", "Pressure", "Battery", "Pod A", "Pod B", "Case")
        val parts = order.mapNotNull { label -> readings.firstOrNull { it.label == label }?.let { r ->
            if (label == "Battery") "🔋${r.value}" else if (label.startsWith("Pod") || label == "Case") "$label ${r.value}" else r.value
        } }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /**
     * BTHome v2 (open sensor format, used by many DIY and Home Assistant sensors): a device-info byte, then objects of
     * an id byte and a fixed-size value. Encrypted payloads are skipped. Parsing stops at the first id it does not know,
     * because the size of an unknown object is not known.
     */
    fun bthome(b: ByteArray): List<Reading> {
        if (b.isEmpty()) return emptyList()
        val info = u8(b, 0)
        if (info and 1 != 0 || (info ushr 5) != 2) return emptyList() // encrypted, or not version 2
        val out = ArrayList<Reading>()
        var i = 1
        fun u24(at: Int) = u8(b, at) or (u8(b, at + 1) shl 8) or (u8(b, at + 2) shl 16)
        while (i < b.size) {
            val id = u8(b, i++)
            fun need(n: Int) = i + n <= b.size
            when (id) {
                0x00 -> { if (!need(1)) break; i += 1 }
                0x01 -> { if (!need(1)) break; out += Reading("Battery", "${u8(b, i)} %"); i += 1 }
                0x02 -> { if (!need(2)) break; out += Reading("Temperature", climateText(s16le(b, i) * 0.01)); i += 2 }
                0x45 -> { if (!need(2)) break; out += Reading("Temperature", climateText(s16le(b, i) * 0.1)); i += 2 }
                0x03 -> { if (!need(2)) break; out += Reading("Humidity", f1(u16le(b, i) * 0.01) + " %"); i += 2 }
                0x2E -> { if (!need(1)) break; out += Reading("Humidity", "${u8(b, i)} %"); i += 1 }
                0x04 -> { if (!need(3)) break; out += Reading("Pressure", f1(u24(i) * 0.01) + " hPa"); i += 3 }
                0x05 -> { if (!need(3)) break; out += Reading("Light", f1(u24(i) * 0.01) + " lux"); i += 3 }
                0x0C -> { if (!need(2)) break; out += Reading("Battery voltage", u16le(b, i).toString() + " mV"); i += 2 }
                0x1A -> { if (!need(1)) break; out += Reading("Door", if (u8(b, i) == 0) "closed" else "open"); i += 1 }
                0x2D -> { if (!need(1)) break; out += Reading("Window", if (u8(b, i) == 0) "closed" else "open"); i += 1 }
                0x21 -> { if (!need(1)) break; out += Reading("Motion", if (u8(b, i) == 0) "clear" else "detected"); i += 1 }
                0x0F -> { if (!need(1)) break; out += Reading("Switch", if (u8(b, i) == 0) "off" else "on"); i += 1 }
                0x08 -> { if (!need(2)) break; out += Reading("Dew point", climateText(s16le(b, i) * 0.01)); i += 2 }
                0x0D -> { if (!need(2)) break; out += Reading("PM2.5", u16le(b, i).toString() + " µg/m³"); i += 2 }
                0x0E -> { if (!need(2)) break; out += Reading("PM10", u16le(b, i).toString() + " µg/m³"); i += 2 }
                0x12 -> { if (!need(2)) break; out += Reading("CO2", u16le(b, i).toString() + " ppm"); i += 2 }
                0x13 -> { if (!need(2)) break; out += Reading("TVOC", u16le(b, i).toString() + " µg/m³"); i += 2 }
                0x14 -> { if (!need(2)) break; out += Reading("Moisture", f1(u16le(b, i) * 0.01) + " %"); i += 2 }
                0x2F -> { if (!need(1)) break; out += Reading("Moisture", "${u8(b, i)} %"); i += 1 }
                0x44 -> { if (!need(2)) break; out += Reading("Wind speed", f1(u16le(b, i) * 0.01 * 2.236936) + " mph"); i += 2 }
                0x5E -> { if (!need(2)) break; out += Reading("Wind direction", f1(u16le(b, i) * 0.01) + " °"); i += 2 }
                0x46 -> { if (!need(1)) break; out += Reading("UV index", f1(u8(b, i) * 0.1)); i += 1 }
                0x57 -> { if (!need(1)) break; out += Reading("Temperature", climateText(s8(b, i).toDouble())); i += 1 }
                0x5F -> { if (!need(2)) break; out += Reading("Rain", f1(u16le(b, i) * 0.1 / 25.4) + " in"); i += 2 }
                in 0x10..0x2C, 0x3A -> { if (!need(1)) break; i += 1 } // on/off style sensors this app does not name yet
                else -> break
            }
        }
        return out.filter { it.value.isNotBlank() }
    }

    private fun climateText(c: Double) = f1(c) + " °C (" + f1(c * 9 / 5 + 32) + " °F)"

    /** Matter over Bluetooth (service 0xFFF6) while a device waits to be set up: discriminator, vendor id and product id. */
    fun matter(b: ByteArray): List<Reading> {
        if (b.size < 7 || u8(b, 0) != 0x00) return emptyList()
        val disc = u16le(b, 1) and 0x0FFF
        val vendor = u16le(b, 3)
        val product = u16le(b, 5)
        return listOf(Reading("Matter setup", "waiting to be paired (discriminator $disc, vendor 0x%04X, product 0x%04X)".format(vendor, product)))
    }

    private fun s32le(b: ByteArray, i: Int) =
        (u8(b, i) or (u8(b, i + 1) shl 8) or (u8(b, i + 2) shl 16) or (u8(b, i + 3) shl 24))

    /**
     * Open Drone ID / FAA Remote ID over Bluetooth 4 (service 0xFFFA): app code 0x0D, a counter, then one 25-byte message
     * (or a message pack, type 0xF). Drones are required to broadcast this in many countries; nothing here is private data.
     */
    fun remoteId(b: ByteArray): List<Reading> {
        if (b.size < 3 || u8(b, 0) != 0x0D) return emptyList()
        val body = b.copyOfRange(2, b.size)
        val messages = ArrayList<ByteArray>()
        if (body.isNotEmpty() && (u8(body, 0) ushr 4) == 0xF) {
            val size = if (body.size > 1) u8(body, 1) else 0
            val count = if (body.size > 2) u8(body, 2) else 0
            if (size == 25) for (i in 0 until count) {
                val start = 3 + i * size
                if (start + size <= body.size) messages += body.copyOfRange(start, start + size)
            }
        } else if (body.size >= 25) messages += body.copyOfRange(0, 25)
        val out = ArrayList<Reading>()
        for (m in messages) {
            when (u8(m, 0) ushr 4) {
                0 -> {
                    val idType = when (u8(m, 1) ushr 4) { 1 -> "serial number"; 2 -> "registration"; 3 -> "UTM id"; 4 -> "session id"; else -> "id" }
                    val id = String(m, 2, 20, Charsets.US_ASCII).trim { it == '\u0000' || it == ' ' }.filter { it in ' '..'~' }
                    if (id.isNotEmpty()) out += Reading("Remote ID (UAS ID)", "$id ($idType)")
                }
                1 -> {
                    val status = when (u8(m, 1) ushr 4) { 1 -> "on the ground"; 2 -> "airborne"; 3 -> "emergency"; 4 -> "Remote ID system failure"; else -> "not declared" }
                    out += Reading("Remote ID status", status)
                    val lat = s32le(m, 5) * 1e-7
                    val lon = s32le(m, 9) * 1e-7
                    if (!(lat == 0.0 && lon == 0.0) && lat in -90.0..90.0 && lon in -180.0..180.0) {
                        out += Reading("Drone position", "%.5f, %.5f".format(lat, lon))
                    }
                    val rawSpeed = u8(m, 3)
                    if (rawSpeed != 255) {
                        val speed = if (u8(m, 1) and 1 == 0) rawSpeed * 0.25 else rawSpeed * 0.75 + 255 * 0.25
                        out += Reading("Drone speed", f1(io.github.tonyispht.devicealert.core.signal.Distance.metersPerSecondToMph(speed)) + " mph")
                    }
                    val alt = (u8(m, 15) or (u8(m, 16) shl 8)) * 0.5 - 1000
                    if (alt > -999) out += Reading("Drone altitude", f1(io.github.tonyispht.devicealert.core.signal.Distance.metersToFeet(alt)) + " ft")
                }
                4 -> {
                    val lat = s32le(m, 2) * 1e-7
                    val lon = s32le(m, 6) * 1e-7
                    if (!(lat == 0.0 && lon == 0.0) && lat in -90.0..90.0 && lon in -180.0..180.0) {
                        out += Reading("Operator position", "%.5f, %.5f".format(lat, lon))
                    }
                }
            }
        }
        return out
    }

    fun bytes(hex: String): ByteArray {
        val h = hex.filter { it.isLetterOrDigit() }
        return ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
    private fun s8(b: ByteArray, i: Int) = b[i].toInt()
    private fun u16be(b: ByteArray, i: Int) = (u8(b, i) shl 8) or u8(b, i + 1)
    private fun s16be(b: ByteArray, i: Int) = u16be(b, i).toShort().toInt()
    private fun u16le(b: ByteArray, i: Int) = (u8(b, i + 1) shl 8) or u8(b, i)
    private fun s16le(b: ByteArray, i: Int) = u16le(b, i).toShort().toInt()
    private fun u32be(b: ByteArray, i: Int) = (u16be(b, i).toLong() shl 16) or u16be(b, i + 2).toLong()
    private fun f1(v: Double) = "%.1f".format(v)
    private fun f2(v: Double) = "%.2f".format(v)

    private fun climate(tempC: Double, humidity: Double?, source: String): List<Reading> {
        if (tempC < -50 || tempC > 100) return emptyList()
        val r = arrayListOf(Reading("Temperature", f1(tempC) + " °C (" + f1(tempC * 9 / 5 + 32) + " °F)"))
        if (humidity != null && humidity in 0.0..100.0) r += Reading("Humidity", f1(humidity) + " %")
        r += Reading("Decoded as", source)
        return r
    }

    // Govee H5074 / H5075 style thermometers.
    private fun govee(b: ByteArray): List<Reading> {
        val out = ArrayList<Reading>()
        if (b.size >= 6 && u8(b, 0) == 0) {
            out += climate(s16le(b, 1) / 100.0, u16le(b, 3) / 100.0, "Govee H5074 style")
            if (out.isNotEmpty()) out.add(out.size - 1, Reading("Battery", u8(b, 5).coerceAtMost(100).toString() + " %"))
        } else if (b.size == 5 && u8(b, 0) == 0) {
            var v = (u8(b, 1) shl 16) or (u8(b, 2) shl 8) or u8(b, 3)
            val negative = v and 0x800000 != 0
            v = v and 0x7FFFFF
            val t = (v / 1000) / 10.0
            val c = climate(if (negative) -t else t, (v % 1000) / 10.0, "Govee H5075 style")
            if (c.isNotEmpty()) out += c.dropLast(1) + Reading("Battery", (u8(b, 4) and 0x7F).toString() + " %") + c.last()
        }
        return out
    }

    // RuuviTag data format 5 (and the older format 3).
    private fun ruuvi(b: ByteArray): List<Reading> {
        if (b.isEmpty()) return emptyList()
        val out = ArrayList<Reading>()
        if (u8(b, 0) == 5 && b.size >= 18) {
            val rawT = s16be(b, 1)
            val rawH = u16be(b, 3)
            val rawP = u16be(b, 5)
            if (rawT != -32768) out += Reading("Temperature", f1(rawT * 0.005 * 1.0) .let { "$it °C (" + f1(rawT * 0.005 * 9 / 5 + 32) + " °F)" })
            if (rawH != 0xFFFF) out += Reading("Humidity", f1(rawH * 0.0025) + " %")
            if (rawP != 0xFFFF) out += Reading("Pressure", f1((rawP + 50000) / 100.0) + " hPa")
            val power = u16be(b, 13)
            if (power ushr 5 != 0x7FF) out += Reading("Battery voltage", ((power ushr 5) + 1600).toString() + " mV")
            out += Reading("Acceleration", "x ${s16be(b, 7)} y ${s16be(b, 9)} z ${s16be(b, 11)} mg")
            out += Reading("Movement count", u8(b, 15).toString())
            out += Reading("Decoded as", "RuuviTag format 5")
        } else if (u8(b, 0) == 3 && b.size >= 14) {
            val sign = if (u8(b, 2) and 0x80 != 0) -1 else 1
            val t = sign * ((u8(b, 2) and 0x7F) + u8(b, 3) / 100.0)
            out += Reading("Temperature", f1(t) + " °C (" + f1(t * 9 / 5 + 32) + " °F)")
            out += Reading("Humidity", f1(u8(b, 1) * 0.5) + " %")
            out += Reading("Pressure", f1((u16be(b, 4) + 50000) / 100.0) + " hPa")
            out += Reading("Battery voltage", u16be(b, 12).toString() + " mV")
            out += Reading("Decoded as", "RuuviTag format 3")
        }
        return out
    }

    // Apple: iBeacon and AirPods / Beats battery.
    private fun apple(b: ByteArray): List<Reading> {
        if (b.size >= 23 && u8(b, 0) == 0x02 && u8(b, 1) == 0x15) {
            val uuid = (2 until 18).joinToString("") { "%02x".format(u8(b, it)) }
                .let { "${it.substring(0, 8)}-${it.substring(8, 12)}-${it.substring(12, 16)}-${it.substring(16, 20)}-${it.substring(20)}" }
            return listOf(
                Reading("iBeacon UUID", uuid),
                Reading("Major / minor", "${u16be(b, 18)} / ${u16be(b, 20)}"),
                Reading("Calibrated power", "${s8(b, 22)} dBm at 3.3 ft"),
            )
        }
        if (b.size >= 8 && u8(b, 0) == 0x07 && u8(b, 2) == 0x01) {
            fun pct(n: Int) = if (n in 0..10) (n * 10).toString() + " %" else null
            val out = ArrayList<Reading>()
            pct(u8(b, 6) ushr 4)?.let { out += Reading("Pod A", it) }
            pct(u8(b, 6) and 0x0F)?.let { out += Reading("Pod B", it) }
            pct(u8(b, 7) and 0x0F)?.let { out += Reading("Case", it) }
            val flags = u8(b, 7) ushr 4
            if (out.isNotEmpty()) {
                if (flags and 0x7 != 0) out += Reading("Charging", listOfNotNull("pod".takeIf { flags and 0x3 != 0 }, "case".takeIf { flags and 0x4 != 0 }).joinToString(" + "))
                out += Reading("Decoded as", "Apple proximity pairing (which pod is left/right is not known)")
            }
            return out
        }
        return emptyList()
    }

    // SwitchBot Meter (service data 0xFD3D, older firmware 0x0D00).
    private fun switchBot(b: ByteArray): List<Reading> {
        if (b.size < 6 || (u8(b, 0) and 0x7F) != 0x54) return emptyList()
        val t = (u8(b, 4) and 0x7F) + (u8(b, 3) and 0x0F) / 10.0
        val temp = if (u8(b, 4) and 0x80 != 0) t else -t
        val c = climate(temp, (u8(b, 5) and 0x7F).toDouble(), "SwitchBot Meter")
        return if (c.isEmpty()) c else c.dropLast(1) + Reading("Battery", (u8(b, 2) and 0x7F).toString() + " %") + c.last()
    }

    // Xiaomi thermometers running ATC (13 bytes) or pvvx (15 bytes) custom firmware, service 0x181A.
    private fun atc(b: ByteArray): List<Reading> {
        val out = ArrayList<Reading>()
        if (b.size == 13) {
            val c = climate(s16be(b, 6) / 10.0, u8(b, 8).toDouble(), "ATC custom firmware")
            if (c.isNotEmpty()) out += c.dropLast(1) + Reading("Battery", u8(b, 9).toString() + " %") + Reading("Battery voltage", u16be(b, 10).toString() + " mV") + c.last()
        } else if (b.size >= 15) {
            val c = climate(s16le(b, 6) / 100.0, u16le(b, 8) / 100.0, "pvvx custom firmware")
            if (c.isNotEmpty()) out += c.dropLast(1) + Reading("Battery", u8(b, 12).toString() + " %") + Reading("Battery voltage", u16le(b, 10).toString() + " mV") + c.last()
        }
        return out
    }

    // Inkbird IBS-TH ("sps" with humidity, "tps" probe): the temperature sits in the company id field.
    private fun inkbird(m: Map<Int, String>, name: String?): List<Reading> {
        val n = name?.lowercase() ?: return emptyList()
        if ((n != "sps" && n != "tps") || m.isEmpty()) return emptyList()
        val (cid, hex) = m.entries.last().let { it.key to bytes(it.value) }
        if (hex.size < 6) return emptyList()
        val t = (if (cid >= 0x8000) cid - 0x10000 else cid) / 100.0
        val c = climate(t, if (n == "sps") u16le(hex, 0) / 100.0 else null, "Inkbird")
        return if (c.isEmpty()) c else c.dropLast(1) + Reading("Battery", u8(hex, 5).coerceAtMost(100).toString() + " %") + c.last()
    }

    // ThermoPro TP35x thermometers: temperature and humidity after the company id, which is really data.
    private fun thermoPro(m: Map<Int, String>, name: String?): List<Reading> {
        if (name == null || !name.startsWith("TP35") || m.isEmpty()) return emptyList()
        val (cid, hex) = m.entries.last().let { it.key to bytes(it.value) }
        val full = byteArrayOf((cid and 0xFF).toByte(), ((cid ushr 8) and 0xFF).toByte()) + hex
        if (full.size < 4) return emptyList()
        return climate(s16le(full, 1) / 10.0, u8(full, 3).toDouble(), "ThermoPro")
    }

    // Qingping sensors (service data 0xFDCD): a header, then type-length-value records.
    private fun qingping(b: ByteArray): List<Reading> {
        var i = 8
        var temp: Double? = null
        var hum: Double? = null
        var battery: Int? = null
        while (i + 2 <= b.size) {
            val type = u8(b, i)
            val len = u8(b, i + 1)
            if (i + 2 + len > b.size) break
            if (type == 1 && len == 4) { temp = s16le(b, i + 2) / 10.0; hum = u16le(b, i + 4) / 10.0 }
            if (type == 2 && len == 1) battery = u8(b, i + 2)
            i += 2 + len
        }
        val t = temp ?: return emptyList()
        val c = climate(t, hum, "Qingping")
        return if (c.isEmpty() || battery == null) c else c.dropLast(1) + Reading("Battery", "$battery %") + c.last()
    }

    private val urlExpansions = listOf(".com/", ".org/", ".edu/", ".net/", ".info/", ".biz/", ".gov/", ".com", ".org", ".edu", ".net", ".info", ".biz", ".gov")

    // Eddystone UID, URL and TLM frames (service data 0xFEAA).
    private fun eddystone(b: ByteArray): List<Reading> {
        if (b.isEmpty()) return emptyList()
        return when (u8(b, 0)) {
            0x00 -> if (b.size >= 18) listOf(
                Reading("Eddystone UID", (2 until 12).joinToString("") { "%02x".format(u8(b, it)) } + " / " + (12 until 18).joinToString("") { "%02x".format(u8(b, it)) }),
                Reading("Calibrated power", "${s8(b, 1)} dBm at 0 m"),
            ) else emptyList()
            0x10 -> if (b.size >= 4) {
                val scheme = listOf("http://www.", "https://www.", "http://", "https://").getOrNull(u8(b, 2)) ?: ""
                val body = (3 until b.size).joinToString("") { i ->
                    val v = u8(b, i)
                    urlExpansions.getOrNull(v) ?: if (v in 32..126) v.toChar().toString() else ""
                }
                listOf(Reading("Eddystone URL", scheme + body))
            } else emptyList()
            0x20 -> if (b.size >= 14) {
                val out = arrayListOf<Reading>()
                val mv = u16be(b, 2)
                if (mv != 0) out += Reading("Battery voltage", "$mv mV")
                val rawT = s16be(b, 4)
                if (rawT != -32768) out += Reading("Temperature", f1(rawT / 256.0) + " °C (" + f1(rawT / 256.0 * 9 / 5 + 32) + " °F)")
                out += Reading("Adverts sent", u32be(b, 6).toString())
                out += Reading("Uptime", f1(u32be(b, 10) / 10.0 / 3600.0) + " h")
                out
            } else emptyList()
            else -> emptyList()
        }
    }
}
