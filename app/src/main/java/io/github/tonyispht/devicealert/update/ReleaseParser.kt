package io.github.tonyispht.devicealert.update

import io.github.tonyispht.devicealert.core.AppVersion
import org.json.JSONArray

/** A newer release that can be installed. [sha256] is the checksum GitHub reports for the APK, or null. */
data class UpdateInfo(
    val versionName: String,
    val tag: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val sha256: String?,
    val notes: String,
    val prerelease: Boolean,
)

object ReleaseParser {

    /**
     * Picks the newest release that is newer than [currentVersion] and has an APK. Drafts are never used;
     * pre-releases only when [includePrereleases] is true. Returns null when the app is up to date or the
     * data cannot be read.
     */
    fun newestUpdate(json: String, currentVersion: String, includePrereleases: Boolean): UpdateInfo? {
        val releases = runCatching { JSONArray(json) }.getOrNull() ?: return null
        var best: UpdateInfo? = null
        for (i in 0 until releases.length()) {
            val r = releases.optJSONObject(i) ?: continue
            if (r.optBoolean("draft")) continue
            val pre = r.optBoolean("prerelease")
            if (pre && !includePrereleases) continue
            val tag = r.optString("tag_name")
            if (!AppVersion.isNewer(tag, currentVersion)) continue
            val assets = r.optJSONArray("assets") ?: continue
            var apk: org.json.JSONObject? = null
            for (j in 0 until assets.length()) {
                val a = assets.optJSONObject(j) ?: continue
                if (a.optString("name").endsWith(".apk", ignoreCase = true)) { apk = a; break }
            }
            val asset = apk ?: continue
            val url = asset.optString("browser_download_url")
            if (!UpdateConfig.isAllowedDownloadUrl(url)) continue
            val digest = asset.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase()
            val candidate = UpdateInfo(
                versionName = tag.removePrefix("v"),
                tag = tag,
                apkUrl = url,
                sizeBytes = asset.optLong("size"),
                sha256 = digest,
                notes = r.optString("body").trim().take(MAX_NOTES),
                prerelease = pre,
            )
            if (best == null || AppVersion.isNewer(candidate.tag, best.tag)) best = candidate
        }
        return best
    }

    private const val MAX_NOTES = 800
}
