package io.github.tonyispht.devicealert.core

/**
 * Remembers which devices are snoozed and until when. [initial] and [onChange] let the caller keep it across restarts,
 * in which case [clock] must be wall-clock time. Not thread-safe.
 */
class SnoozeBook(
    private val clock: Clock,
    initial: Map<String, Long> = emptyMap(),
    private val onChange: (Map<String, Long>) -> Unit = {},
) {
    private val until = HashMap<String, Long>(initial)

    /** Snoozes [address] (any MAC form) for [durationMillis] starting now. */
    fun snooze(address: String, durationMillis: Long) {
        val now = clock.nowMillis()
        until.values.removeAll { now >= it }
        until[key(address)] = now + durationMillis
        onChange(until.toMap())
    }

    /** True while the snooze runs. A snooze ends at exactly its end time. */
    fun isSnoozed(address: String): Boolean {
        val k = key(address)
        val end = until[k] ?: return false
        if (clock.nowMillis() >= end) {
            until.remove(k)
            return false
        }
        return true
    }

    fun clear(address: String) {
        if (until.remove(key(address)) != null) onChange(until.toMap())
    }

    private fun key(address: String) = MacAddress.normalize(address) ?: address.uppercase()
}
