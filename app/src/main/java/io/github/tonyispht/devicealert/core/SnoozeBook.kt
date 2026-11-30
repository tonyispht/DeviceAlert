package io.github.tonyispht.devicealert.core

/** Remembers which devices are snoozed and until when. In memory only. Not thread-safe. */
class SnoozeBook(private val clock: Clock) {
    private val until = HashMap<String, Long>()

    /** Snoozes [address] (any MAC form) for [durationMillis] starting now. */
    fun snooze(address: String, durationMillis: Long) {
        until[key(address)] = clock.nowMillis() + durationMillis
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
        until.remove(key(address))
    }

    private fun key(address: String) = MacAddress.normalize(address) ?: address.uppercase()
}
