package io.github.tonyispht.devicealert.update

/** Where updates come from. Only this repository's public GitHub releases are ever contacted. */
object UpdateConfig {
    const val RELEASES_URL = "https://api.github.com/repos/tonyispht/DeviceAlert/releases?per_page=10"
    private const val DOWNLOAD_PREFIX = "https://github.com/tonyispht/DeviceAlert/releases/download/"

    fun isAllowedDownloadUrl(url: String): Boolean = url.startsWith(DOWNLOAD_PREFIX) && !url.contains("..")

    /** After redirects the file may come from GitHub's release storage hosts. */
    fun isAllowedFinalHost(host: String?): Boolean =
        host != null && (host == "github.com" || host.endsWith(".githubusercontent.com"))
}
