package io.github.tonyispht.devicealert.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.tonyispht.devicealert.core.ScanModeSetting
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private fun repo(file: File, scope: CoroutineScope) =
        SettingsRepository(PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }))

    @Test fun settingsSurviveANewProcess() = runBlocking {
        val file = File(folder.root, "settings.preferences_pb")
        val first = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val a = repo(file, first)
        a.setScanMode(ScanModeSetting.LOW_LATENCY)
        a.setClassicDiscovery(true)
        a.setVibrate(false)
        a.setMonitoringDesired(true)
        a.setVehicleWifi(true)
        first.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin() // "process dies"

        val second = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val s = repo(file, second).settings.first()
        second.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin()
        assertEquals(ScanModeSetting.LOW_LATENCY, s.scanMode)
        assertTrue(s.classicDiscovery)
        assertEquals(false, s.vibrate)
        assertTrue(s.monitoringDesired)
        assertTrue(s.vehicleWifi)
    }
}
