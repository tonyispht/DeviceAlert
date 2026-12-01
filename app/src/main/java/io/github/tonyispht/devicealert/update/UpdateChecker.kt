package io.github.tonyispht.devicealert.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * The app's only network code. It makes HTTPS GET requests to GitHub for the release list and the APK, sends no
 * identifiers or data about you, and does nothing unless the user asks or turned automatic checks on.
 */
class UpdateChecker(private val currentVersion: String, private val userAgent: String) {

    /** Returns the update, or null if up to date. Throws IOException on network problems. */
    suspend fun check(includePrereleases: Boolean): UpdateInfo? = withContext(Dispatchers.IO) {
        val body = get(UpdateConfig.RELEASES_URL, accept = "application/vnd.github+json").use { it.readText() }
        ReleaseParser.newestUpdate(body, currentVersion, includePrereleases)
    }

    /** Downloads the APK to [target], reporting bytes done. Verifies the SHA-256 when GitHub supplied one. */
    suspend fun download(info: UpdateInfo, target: File, onProgress: (Long, Long) -> Unit) = withContext(Dispatchers.IO) {
        require(UpdateConfig.isAllowedDownloadUrl(info.apkUrl)) { "Unexpected download address" }
        target.parentFile?.mkdirs()
        target.delete()
        val conn = open(info.apkUrl, accept = "application/octet-stream")
        try {
            if (!UpdateConfig.isAllowedFinalHost(conn.url.host)) throw IOException("Unexpected download host")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: info.sizeBytes
            conn.inputStream.use { input ->
                target.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        onProgress(done, total)
                    }
                }
            }
        } catch (e: Exception) {
            target.delete()
            throw e
        } finally {
            conn.disconnect()
        }
        if (info.sizeBytes > 0 && target.length() != info.sizeBytes) {
            target.delete()
            throw IOException("Download incomplete")
        }
        info.sha256?.let { expected ->
            if (!Sha256.hex(target).equals(expected, ignoreCase = true)) {
                target.delete()
                throw IOException("Checksum does not match the release")
            }
        }
    }

    private fun get(url: String, accept: String): java.io.Reader {
        val conn = open(url, accept)
        return conn.inputStream.reader()
    }

    private fun open(url: String, accept: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", userAgent)
        conn.setRequestProperty("Accept", accept)
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            throw IOException("GitHub answered ${conn.responseCode}")
        }
        return conn
    }
}
