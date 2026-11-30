package io.github.tonyispht.devicealert.data

import android.content.Context
import io.github.tonyispht.devicealert.core.EventLogBuffer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Small on-device event log (service start/stop, boot, scanner status changes). It survives process death so
 * "why did it stop overnight" can be answered. It never records addresses or names; export redacts again.
 */
class EventLogStore(context: Context) {
    private val file = File(context.filesDir, "events.log")
    private val lock = Any()
    private val buffer = EventLogBuffer(initial = readLines())

    fun add(text: String) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        synchronized(lock) {
            buffer.add("$stamp $text")
            runCatching { file.writeText(buffer.all().joinToString("\n")) }
        }
    }

    fun lines(): List<String> = synchronized(lock) { buffer.all() }

    fun clear() = synchronized(lock) {
        buffer.clear()
        runCatching { file.delete() }
    }

    private fun readLines(): List<String> = runCatching { if (file.exists()) file.readLines() else emptyList() }.getOrDefault(emptyList())
}
