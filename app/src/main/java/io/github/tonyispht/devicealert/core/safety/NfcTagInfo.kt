package io.github.tonyispht.devicealert.core.safety

import java.net.URI

/** What the web link on a tag says about it. */
data class NfcTagInfo(
    val url: String,
    val host: String?,
    /** The tracker maker whose site the link points to, or null when it is not a known one. */
    val maker: String?,
    /** True only for ordinary web links, which are the only ones the app offers to open. */
    val canOpen: Boolean,
) {
    companion object {
        private val MAKERS = listOf(
            "found.apple.com" to "Apple (AirTag or Find My accessory)",
            "find-my.google.com" to "Google (Find Hub)",
            "spot-pa.googleapis.com" to "Google (Find Hub)",
            "android.com" to "Google (Find Hub)",
            "smartthings.com" to "Samsung",
            "samsung.com" to "Samsung",
            "tile.com" to "Tile",
            "chipolo.net" to "Chipolo",
            "pebblebee.com" to "Pebblebee",
        )

        fun of(url: String): NfcTagInfo {
            val uri = runCatching { URI(url.trim()) }.getOrNull()
            val scheme = uri?.scheme?.lowercase()
            val web = scheme == "https" || scheme == "http"
            val host = uri?.host?.lowercase()
            val maker = if (web && host != null) MAKERS.firstOrNull { (domain, _) -> host == domain || host.endsWith(".$domain") }?.second else null
            return NfcTagInfo(url.trim(), host, maker, web && host != null)
        }
    }
}
