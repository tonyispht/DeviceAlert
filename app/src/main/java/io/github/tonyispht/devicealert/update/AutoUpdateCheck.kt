package io.github.tonyispht.devicealert.update

import android.content.Context
import io.github.tonyispht.devicealert.AppContainer
import kotlinx.coroutines.flow.first

/** Looks for a new release when the app opens, at most once a day, only if the user switched it on. */
object AutoUpdateCheck {
    const val INTERVAL_MILLIS = 24L * 60 * 60 * 1000

    /** Pure rule, tested separately. */
    fun isDue(enabled: Boolean, lastCheckMillis: Long, nowMillis: Long): Boolean =
        enabled && (lastCheckMillis == 0L || nowMillis - lastCheckMillis >= INTERVAL_MILLIS || nowMillis < lastCheckMillis)

    suspend fun runIfDue(container: AppContainer, context: Context) {
        val settings = container.settingsRepository.settings.first()
        val now = System.currentTimeMillis()
        if (!isDue(settings.autoUpdateCheck, settings.lastUpdateCheckMillis, now)) return
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: return
        // Record the attempt first so a failing network does not make the app retry on every launch.
        container.settingsRepository.setLastUpdateCheck(now)
        runCatching { UpdateChecker(version, "DeviceAlert/$version (update check)").check(settings.updatePrereleases) }
            .onSuccess { container.availableUpdate.value = it }
            .onFailure { container.eventLog.add("automatic update check failed: ${it.javaClass.simpleName}") }
    }
}
