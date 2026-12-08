package io.github.tonyispht.devicealert.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.SystemClock
import androidx.core.content.ContextCompat
import io.github.tonyispht.devicealert.core.Clock
import io.github.tonyispht.devicealert.core.MacAddress
import io.github.tonyispht.devicealert.core.MapMath
import io.github.tonyispht.devicealert.data.SpotDao
import io.github.tonyispht.devicealert.data.SpotEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Notes where the phone was when it heard each device, while the "record locations" switch is on. GPS is only used
 * while a scan is feeding it. Everything stays on the phone. Runs on the main thread.
 */
class SpotLogger(
    context: Context,
    private val scope: CoroutineScope,
    private val dao: SpotDao,
    wanted: Flow<Boolean>,
    private val clock: Clock,
) {
    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(LocationManager::class.java)
    private var enabled = false
    private var listening = false
    private var lastFed = NEVER
    private val pending = HashMap<Triple<String, Int, Int>, SpotEntity>()
    private val listener = LocationListener { _fix.value = it }

    private val _fix = MutableStateFlow<Location?>(null)

    /** The latest position, while listening. */
    val fix: StateFlow<Location?> = _fix.asStateFlow()

    init {
        scope.launch {
            wanted.distinctUntilChanged().collect {
                enabled = it
                if (!it) {
                    stop()
                    pending.clear()
                }
            }
        }
        scope.launch {
            while (true) {
                delay(FLUSH_MILLIS)
                flush()
                if (clock.nowMillis() - lastFed > IDLE_MILLIS) stop()
            }
        }
    }

    /** Where the phone is, only while recording and only when the fix is recent and accurate. */
    fun position(): Pair<Double, Double>? {
        val here = _fix.value ?: return null
        if (SystemClock.elapsedRealtimeNanos() - here.elapsedRealtimeNanos > MAX_FIX_AGE_NANOS) return null
        if (!here.hasAccuracy() || here.accuracy > MAX_ACCURACY_METERS) return null
        return here.latitude to here.longitude
    }

    /** A device heard just now. */
    fun offer(address: String, name: String?, rssi: Int) {
        if (!enabled) return
        lastFed = clock.nowMillis()
        start()
        val here = _fix.value ?: return
        // An old or vague position would put the device in the wrong place.
        if (SystemClock.elapsedRealtimeNanos() - here.elapsedRealtimeNanos > MAX_FIX_AGE_NANOS) return
        if (!here.hasAccuracy() || here.accuracy > MAX_ACCURACY_METERS) return
        val mac = MacAddress.normalize(address) ?: address.uppercase()
        val now = System.currentTimeMillis()
        val row = SpotEntity(mac, MapMath.cell(here.latitude), MapMath.cell(here.longitude), here.latitude, here.longitude, rssi, name, now, now)
        val key = Triple(row.address, row.cellLat, row.cellLon)
        pending[key] = pending[key]?.merge(row) ?: row
    }

    @SuppressLint("MissingPermission") // checked on the first line, and SecurityException is caught
    private fun start() {
        if (listening || ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        listening = runCatching {
            manager.requestLocationUpdates(
                LocationManager.FUSED_PROVIDER,
                LocationRequest.Builder(UPDATE_MILLIS).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build(),
                appContext.mainExecutor,
                listener,
            )
        }.isSuccess
    }

    private fun stop() {
        if (!listening) return
        listening = false
        runCatching { manager.removeUpdates(listener) }
        _fix.value = null
    }

    private suspend fun flush() {
        if (pending.isEmpty()) return
        val rows = pending.values.toList()
        pending.clear()
        runCatching {
            dao.addAll(rows)
            dao.trimToCount(MAX_ROWS)
        }
    }

    companion object {
        const val MAX_ROWS = 20_000
        private const val FLUSH_MILLIS = 15_000L
        private const val IDLE_MILLIS = 90_000L
        private const val UPDATE_MILLIS = 5_000L
        private const val MAX_FIX_AGE_NANOS = 30_000_000_000L
        private const val MAX_ACCURACY_METERS = 50f
        private const val NEVER = -1_000_000_000L
    }
}
