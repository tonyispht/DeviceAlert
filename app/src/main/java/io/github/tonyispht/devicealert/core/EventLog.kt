package io.github.tonyispht.devicealert.core

/** Keeps the newest [capacity] lines. Pure, so it can be tested without Android. */
class EventLogBuffer(private val capacity: Int = DEFAULT_CAPACITY, initial: List<String> = emptyList()) {
    private val lines = ArrayDeque<String>(initial.takeLast(capacity))

    fun add(line: String) {
        lines.addLast(line.replace('\n', ' ').take(MAX_LINE))
        while (lines.size > capacity) lines.removeFirst()
    }

    fun all(): List<String> = lines.toList()

    fun clear() = lines.clear()

    companion object {
        const val DEFAULT_CAPACITY = 300
        const val MAX_LINE = 300
    }
}

/** Removes anything that could identify a device before a log leaves the app. */
object LogRedactor {
    private val mac = Regex("(?i)\\b([0-9a-f]{2}[:-]){5}[0-9a-f]{2}\\b")

    /** Replaces MAC addresses, and any of [names] (watch list labels and device names), with placeholders. */
    fun redact(text: String, names: Collection<String> = emptyList()): String {
        var out = mac.replace(text, "XX:XX:XX:XX:XX:XX")
        for (name in names.filter { it.length >= 2 }.sortedByDescending { it.length }) {
            out = out.replace(name, "<name>", ignoreCase = true)
        }
        return out
    }
}
