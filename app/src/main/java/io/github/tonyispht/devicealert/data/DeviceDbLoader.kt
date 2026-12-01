package io.github.tonyispht.devicealert.data

import android.content.Context
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentifier

/** Reads the device database that ships inside the app (assets/devicedb). */
object DeviceDbLoader {
    /** A rule file the user downloaded, used only while it is newer than the one inside the app. */
    private fun newerRules(context: Context): String? {
        val saved = io.github.tonyispht.devicealert.update.RulesUpdater.savedFile(context)
        if (!saved.exists()) return null
        val text = runCatching { saved.readText() }.getOrNull() ?: return null
        val v = io.github.tonyispht.devicealert.update.RulesUpdater.versionOf(text) ?: return null
        return text.takeIf { v > io.github.tonyispht.devicealert.update.RulesUpdater.bundledVersion(context) }
    }

    fun load(context: Context): DeviceIdentifier {
        fun bytes(name: String) = context.assets.open("devicedb/$name").use { it.readBytes() }
        fun text(name: String) = String(bytes(name), Charsets.UTF_8)
        return DeviceIdentifier.fromData(
            ouiBytes = bytes("oui.bin"),
            companiesTsv = text("companies.tsv"),
            servicesTsv = text("services.tsv"),
            rulesTsv = newerRules(context) ?: text("fingerprints.tsv"),
            metaText = text("meta.txt"),
        )
    }
}
