package io.github.tonyispht.devicealert

import android.content.Context
import io.github.tonyispht.devicealert.data.AppDatabase
import io.github.tonyispht.devicealert.data.WatchListRepository

/** Manual dependency injection: one place that builds long-lived objects. */
class AppContainer(context: Context) {
    private val database: AppDatabase = AppDatabase.create(context)
    val watchListRepository: WatchListRepository = WatchListRepository(database.watchEntryDao())
}
