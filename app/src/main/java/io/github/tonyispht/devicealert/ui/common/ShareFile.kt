package io.github.tonyispht.devicealert.ui.common

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Sharing big text. Android refuses intents that carry more than about 1 MB, so a long backup or a collection export
 * is written to a file in the app's private cache and shared as a file. Nothing leaves the phone except through the
 * app the user picks in the share sheet.
 */
object ShareFile {
    /** Text up to this size can go straight in the share intent. */
    const val MAX_INLINE_CHARS = 100_000

    private fun dir(context: Context) = File(context.cacheDir, "exports")

    /** Removes files from earlier shares. Called when the app starts. */
    fun clean(context: Context) {
        dir(context).listFiles()?.forEach { it.delete() }
    }

    fun shareText(context: Context, text: String, subject: String, chooserTitle: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, chooserTitle))
    }

    /** Writes [text] to a file named [fileName] and opens the share sheet for it. */
    suspend fun shareFile(context: Context, fileName: String, mime: String, text: String, subject: String, chooserTitle: String) {
        val uri = withContext(Dispatchers.IO) {
            val d = dir(context).apply { mkdirs() }
            d.listFiles()?.forEach { it.delete() }
            val f = File(d, fileName)
            f.writeText(text, Charsets.UTF_8)
            FileProvider.getUriForFile(context, "${context.packageName}.files", f)
        }
        val send = Intent(Intent.ACTION_SEND)
            .setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(fileName, uri)
        context.startActivity(Intent.createChooser(send, chooserTitle))
    }
}
