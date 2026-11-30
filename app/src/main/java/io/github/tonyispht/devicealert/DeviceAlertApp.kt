package io.github.tonyispht.devicealert

import android.app.Application

class DeviceAlertApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
