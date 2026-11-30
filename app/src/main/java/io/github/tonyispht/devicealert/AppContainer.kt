package io.github.tonyispht.devicealert

import android.content.Context
import io.github.tonyispht.devicealert.core.MonotonicClock
import io.github.tonyispht.devicealert.core.ScanRateLimiter
import io.github.tonyispht.devicealert.data.AppDatabase
import io.github.tonyispht.devicealert.data.SettingsRepository
import io.github.tonyispht.devicealert.data.WatchListRepository
import io.github.tonyispht.devicealert.service.MonitoringState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency injection: one place that builds long-lived objects. */
class AppContainer(context: Context) {
    private val database: AppDatabase = AppDatabase.create(context)

    /** For work that must outlive a screen or the service, such as persisting a setting. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val watchListRepository: WatchListRepository = WatchListRepository(database.watchEntryDao())
    val settingsRepository: SettingsRepository = SettingsRepository(context)
    val monitoringState: MonitoringState = MonitoringState()

    /** The single limiter every BLE scan start (monitoring and Scan nearby) must go through. */
    val scanRateLimiter: ScanRateLimiter = ScanRateLimiter(MonotonicClock)
}
