package io.github.tonyispht.devicealert.core

/** Dotted version numbers such as 0.2.1. A leading "v" and anything after a "-" (like -beta) is ignored. */
object AppVersion {
    fun parse(text: String): List<Int>? {
        val core = text.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
        if (core.isEmpty()) return null
        val parts = core.split('.').map { it.toIntOrNull() ?: return null }
        return parts
    }

    /** Positive when [a] is newer than [b], negative when older, 0 when equal. Null if either is not a version. */
    fun compare(a: String, b: String): Int? {
        val x = parse(a) ?: return null
        val y = parse(b) ?: return null
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    fun isNewer(candidate: String, current: String): Boolean = (compare(candidate, current) ?: 0) > 0
}
