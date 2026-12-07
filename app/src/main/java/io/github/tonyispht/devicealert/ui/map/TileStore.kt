package io.github.tonyispht.devicealert.ui.map

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class TileId(val z: Int, val x: Int, val y: Int)

/**
 * OpenStreetMap street tiles, used only while the Streets switch is on. Follows the tile server's usage policy: the app
 * names itself, asks for two tiles at a time at most, only for what is on screen, and keeps them for a week.
 */
class TileStore(context: Context) {
    private val dir = File(context.applicationContext.cacheDir, "tiles")
    private val userAgent = "DeviceAlert/" +
        (runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?") +
        " (+https://github.com/tonyispht/DeviceAlert)"
    private val memory = LruCache<TileId, ImageBitmap>(80)
    private val gate = Semaphore(2)

    fun cached(id: TileId): ImageBitmap? = memory.get(id)

    suspend fun load(id: TileId): ImageBitmap? = memory.get(id) ?: gate.withPermit {
        withContext(Dispatchers.IO) {
            val file = File(dir, "${id.z}_${id.x}_${id.y}.png")
            val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < KEEP_MILLIS
            if (!fresh) runCatching { download(id, file) }
            // An old copy is better than nothing when there is no connection.
            if (!file.exists()) null else BitmapFactory.decodeFile(file.path)?.asImageBitmap()?.also { memory.put(id, it) }
        }
    }

    private fun download(id: TileId, into: File) {
        val connection = URL("https://tile.openstreetmap.org/${id.z}/${id.x}/${id.y}.png").openConnection() as HttpURLConnection
        try {
            connection.setRequestProperty("User-Agent", userAgent)
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            if (connection.responseCode != 200) return
            dir.mkdirs()
            val part = File(into.path + ".part")
            connection.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
            part.renameTo(into)
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val KEEP_MILLIS = 7L * 24 * 60 * 60 * 1000
    }
}
