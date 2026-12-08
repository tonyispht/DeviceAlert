package io.github.tonyispht.devicealert.lock

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import io.github.tonyispht.devicealert.core.safety.PinLock
import java.security.SecureRandom

/** The app lock: stored PIN hash and whether the app is open right now. Never part of a backup. */
class AppLock(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("app_lock", Context.MODE_PRIVATE)
    private var unlocked = false
    private var leftAt: Long? = null

    val enabled: Boolean get() = prefs.contains(HASH)

    var biometric: Boolean
        get() = prefs.getBoolean(BIOMETRIC, false)
        set(value) = prefs.edit().putBoolean(BIOMETRIC, value).apply()

    fun setPin(pin: String) {
        require(PinLock.valid(pin))
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString(SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(HASH, Base64.encodeToString(PinLock.hash(pin, salt), Base64.NO_WRAP))
            .remove(FAILS).remove(UNTIL)
            .apply()
        unlocked = true
        leftAt = null
    }

    fun disable() {
        prefs.edit().clear().apply()
    }

    /** Milliseconds until another PIN may be tried. */
    fun waitLeft(): Long = (prefs.getLong(UNTIL, 0) - System.currentTimeMillis()).coerceIn(0, 15 * 60_000L)

    fun check(pin: String): Boolean {
        if (waitLeft() > 0) return false
        val salt = Base64.decode(prefs.getString(SALT, null) ?: return false, Base64.NO_WRAP)
        val hash = Base64.decode(prefs.getString(HASH, null) ?: return false, Base64.NO_WRAP)
        return if (PinLock.matches(pin, salt, hash)) {
            prefs.edit().remove(FAILS).remove(UNTIL).apply()
            true
        } else {
            val fails = prefs.getInt(FAILS, 0) + 1
            prefs.edit().putInt(FAILS, fails).putLong(UNTIL, System.currentTimeMillis() + PinLock.waitMillis(fails)).apply()
            false
        }
    }

    fun unlock() {
        unlocked = true
        leftAt = null
    }

    /** The app's screen went out of sight. */
    fun leave() {
        if (unlocked && leftAt == null) leftAt = SystemClock.elapsedRealtime()
    }

    /** Whether the lock screen must be shown now. A short absence (a system picker, a glance away) does not lock. */
    fun needsUnlock(): Boolean {
        if (!enabled) return false
        val left = leftAt
        if (left != null && SystemClock.elapsedRealtime() - left > GRACE_MILLIS) unlocked = false
        if (unlocked) leftAt = null
        return !unlocked
    }

    private companion object {
        const val SALT = "salt"
        const val HASH = "hash"
        const val BIOMETRIC = "biometric"
        const val FAILS = "fails"
        const val UNTIL = "until"
        const val GRACE_MILLIS = 15_000L
    }
}
