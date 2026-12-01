package io.github.tonyispht.devicealert.update

import android.content.Context
import io.github.tonyispht.devicealert.core.devicedb.DeviceIdentifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** What happened when the rule file was checked. */
sealed interface RulesUpdateResult {
    data class Updated(val version: String, val rules: Int) : RulesUpdateResult
    data class UpToDate(val version: String) : RulesUpdateResult
    data class Failed(val reason: String) : RulesUpdateResult
}

/**
 * Downloads a newer device-rule file (fingerprints.tsv) from the project's GitHub repository, so recognition can improve
 * without a new APK. Only rules about naming devices are replaced; nothing else is downloaded. Runs only when the user
 * taps the button. The file is checked before it is used and the bundled rules stay as the fallback.
 */
class RulesUpdater(private val context: Context, private val identifier: DeviceIdentifier) {
    suspend fun update(): RulesUpdateResult = withContext(Dispatchers.IO) {
        try {
            val text = download()
            val bundled = bundledVersion(context)
            val current = maxOf(bundled, savedVersion(context) ?: "")
            when (val v = validate(text, current)) {
                is Validation.Bad -> RulesUpdateResult.Failed(v.reason)
                is Validation.Same -> RulesUpdateResult.UpToDate(current)
                is Validation.Good -> {
                    save(context, text)
                    identifier.setBaseRules(DeviceIdentifier.parseRules(text))
                    RulesUpdateResult.Updated(v.version, v.rules)
                }
            }
        } catch (e: IOException) {
            RulesUpdateResult.Failed("Could not download: ${e.message ?: "network error"}")
        } catch (e: Exception) {
            RulesUpdateResult.Failed("Could not update: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun download(): String {
        val conn = URL(URL_RULES).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "DeviceAlert-rules")
        try {
            if (conn.responseCode !in 200..299) throw IOException("GitHub answered ${conn.responseCode}")
            val bytes = conn.inputStream.use { readUpTo(it, MAX_BYTES + 1) }
            if (bytes.size > MAX_BYTES) throw IOException("file is too large")
            return String(bytes, Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }

    sealed interface Validation {
        data class Good(val version: String, val rules: Int) : Validation
        data object Same : Validation
        data class Bad(val reason: String) : Validation
    }

    companion object {
        const val URL_RULES = "https://raw.githubusercontent.com/tonyispht/DeviceAlert/main/app/src/main/assets/devicedb/fingerprints.tsv"
        const val MAX_BYTES = 400_000
        private const val FILE = "devicedb/fingerprints.tsv"
        private val VERSION = Regex("^# rules-version: (\\d{8,12})\\s*$", RegexOption.MULTILINE)

        /** Reads at most [limit] bytes (InputStream.readNBytes needs Android 13). */
        fun readUpTo(input: java.io.InputStream, limit: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (out.size() < limit) {
                val n = input.read(buf, 0, minOf(buf.size, limit - out.size()))
                if (n < 0) break
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }

        fun versionOf(text: String): String? = VERSION.find(text)?.groupValues?.get(1)

        /** A file is used only when it carries a newer version and nearly every rule line is well formed. */
        fun validate(text: String, currentVersion: String): Validation {
            val version = versionOf(text) ?: return Validation.Bad("the file has no version line")
            if (version <= currentVersion) return Validation.Same
            val lines = text.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.toList()
            val rules = DeviceIdentifier.parseRules(text)
            if (lines.size < 100) return Validation.Bad("the file is too short to be the rule list")
            if (lines.size > 20_000) return Validation.Bad("the file is too long")
            if (rules.size < lines.size * 95 / 100) return Validation.Bad("too many rule lines are malformed")
            val known = setOf("company_data", "company", "service", "combo", "oui", "vendor", "name")
            if (rules.any { it.kind !in known }) return Validation.Bad("the file has an unknown rule kind")
            return Validation.Good(version, rules.size)
        }

        fun bundledVersion(context: Context): String =
            runCatching { context.assets.open("devicedb/fingerprints.tsv").use { String(readUpTo(it, 2000), Charsets.UTF_8) } }
                .getOrNull()?.let { versionOf(it) } ?: ""

        fun savedFile(context: Context) = File(context.filesDir, FILE)

        fun savedVersion(context: Context): String? =
            savedFile(context).takeIf { it.exists() }?.let { runCatching { versionOf(it.readText()) }.getOrNull() }

        private fun save(context: Context, text: String) {
            val f = savedFile(context)
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
    }
}
