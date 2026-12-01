package io.github.tonyispht.devicealert.data

import android.content.Context
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentifier

/** Reads the device database that ships inside the app (assets/devicedb). */
object DeviceDbLoader {
    fun load(context: Context): DeviceIdentifier {
        fun bytes(name: String) = context.assets.open("devicedb/$name").use { it.readBytes() }
        fun text(name: String) = String(bytes(name), Charsets.UTF_8)
        return DeviceIdentifier.fromData(
            ouiBytes = bytes("oui.bin"),
            companiesTsv = text("companies.tsv"),
            servicesTsv = text("services.tsv"),
            rulesTsv = text("fingerprints.tsv"),
            metaText = text("meta.txt"),
        )
    }
}
