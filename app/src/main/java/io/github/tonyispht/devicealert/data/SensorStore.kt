package io.github.tonyispht.devicealert.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import io.github.tonyispht.devicealert.core.SensorHistory
import io.github.tonyispht.devicealert.core.SensorKind
import io.github.tonyispht.devicealert.core.SensorOp
import io.github.tonyispht.devicealert.core.SensorRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Entity(tableName = "resolved_names")
data class ResolvedNameEntity(@PrimaryKey val address: String, val name: String, val timeMillis: Long)

@Entity(tableName = "resolved_models")
data class ResolvedModelEntity(@PrimaryKey val address: String, val model: String, val timeMillis: Long)

@Dao
interface ResolvedNameDao {
    @Query("SELECT * FROM resolved_models")
    suspend fun allModels(): List<ResolvedModelEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putModel(row: ResolvedModelEntity)

    @Query("SELECT * FROM resolved_names")
    suspend fun all(): List<ResolvedNameEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(row: ResolvedNameEntity)

    @Query("DELETE FROM resolved_names WHERE address = :address")
    suspend fun remove(address: String)

    @Query("DELETE FROM resolved_names")
    suspend fun clear()

    @Query("DELETE FROM resolved_models")
    suspend fun clearModels()
}

/** Names read from devices over a connection, kept on the phone so each device is only connected to once. */
class ResolvedNameRepository(private val dao: ResolvedNameDao) {
    suspend fun load(): Map<String, String> = dao.all().associate { it.address to it.name }
    suspend fun save(address: String, name: String, now: Long) = dao.put(ResolvedNameEntity(address, name, now))
    suspend fun loadModels(): Map<String, String> = dao.allModels().associate { it.address to it.model }
    suspend fun saveModel(address: String, model: String, now: Long) = dao.putModel(ResolvedModelEntity(address, model, now))
    suspend fun forget(address: String) = dao.remove(address)
    /** Emits after [clear] so a running scanner can drop what it holds in memory too. */
    val cleared = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    suspend fun clear() {
        dao.clear()
        dao.clearModels()
        cleared.tryEmit(Unit)
    }

    suspend fun count(): Int = dao.all().size

    /** Adds names and models from a backup. Values already saved on this phone are kept. */
    suspend fun merge(names: Map<String, String>, models: Map<String, String>, now: Long) {
        val haveNames = dao.all().map { it.address }.toSet()
        val haveModels = dao.allModels().map { it.address }.toSet()
        names.forEach { (a, n) -> if (a !in haveNames) dao.put(ResolvedNameEntity(a, n, now)) }
        models.forEach { (a, m) -> if (a !in haveModels) dao.putModel(ResolvedModelEntity(a, m, now)) }
    }
}

@Entity(tableName = "sensor_readings", indices = [Index(value = ["address", "kind", "timeMillis"])])
data class SensorReadingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val address: String,
    val kind: String,
    val value: Double,
    val timeMillis: Long,
)

@Entity(tableName = "sensor_rules")
data class SensorRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val address: String,
    val deviceLabel: String,
    val kind: String,
    val op: String,
    val threshold: Double,
    val enabled: Boolean,
)

class SensorSample(val address: String, val kind: SensorKind, val value: Double, val timeMillis: Long)

@Dao
interface SensorDao {
    @Insert
    suspend fun insertReadings(rows: List<SensorReadingEntity>)

    @Query("SELECT * FROM sensor_readings WHERE address = :address AND kind = :kind AND timeMillis >= :since ORDER BY timeMillis")
    suspend fun series(address: String, kind: String, since: Long): List<SensorReadingEntity>

    @Query("SELECT * FROM sensor_readings WHERE id IN (SELECT MAX(id) FROM sensor_readings GROUP BY address, kind)")
    fun observeLatest(): Flow<List<SensorReadingEntity>>

    @Query("DELETE FROM sensor_readings WHERE timeMillis < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)

    @Query("DELETE FROM sensor_readings WHERE address = :address")
    suspend fun deleteFor(address: String)

    @Query("DELETE FROM sensor_readings")
    suspend fun clearReadings()

    @Query("SELECT COUNT(*) FROM sensor_readings")
    suspend fun readingCount(): Int

    @Query("SELECT * FROM sensor_rules ORDER BY id")
    fun observeRules(): Flow<List<SensorRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putRule(row: SensorRuleEntity): Long

    @Query("DELETE FROM sensor_rules WHERE id = :id")
    suspend fun deleteRule(id: Long)

    @Query("UPDATE sensor_rules SET enabled = :enabled WHERE id = :id")
    suspend fun setRuleEnabled(id: Long, enabled: Boolean)
}

/** Sensor values heard in advertisements, kept for a week, plus the alert rules on them. */
class SensorRepository(private val dao: SensorDao) {
    private val lastRecorded = HashMap<String, Long>()

    val latest: Flow<List<SensorSample>> = dao.observeLatest().map { rows ->
        rows.mapNotNull { r -> SensorKind.parse(r.kind)?.let { SensorSample(r.address, it, r.value, r.timeMillis) } }
    }

    val rules: Flow<List<SensorRule>> = dao.observeRules().map { rows ->
        rows.mapNotNull { r ->
            val kind = SensorKind.parse(r.kind) ?: return@mapNotNull null
            val op = SensorOp.entries.firstOrNull { it.name == r.op } ?: return@mapNotNull null
            SensorRule(r.id, r.address, r.deviceLabel, kind, op, r.threshold, r.enabled)
        }
    }

    /** Stores at most one value per device and kind each minute. Returns how many rows were written. */
    suspend fun record(address: String, values: Map<SensorKind, Double>, now: Long): Int {
        val rows = values.mapNotNull { (kind, v) ->
            val key = address + "|" + kind.name
            if (!SensorHistory.shouldRecord(lastRecorded[key], now)) return@mapNotNull null
            lastRecorded[key] = now
            SensorReadingEntity(address = address, kind = kind.name, value = v, timeMillis = now)
        }
        if (rows.isEmpty()) return 0
        dao.insertReadings(rows)
        return rows.size
    }

    suspend fun trim(now: Long) = dao.deleteOlderThan(now - SensorHistory.MAX_AGE_MILLIS)

    suspend fun series(address: String, kind: SensorKind, sinceMillis: Long): List<Pair<Long, Double>> =
        dao.series(address, kind.name, sinceMillis).map { it.timeMillis to it.value }

    suspend fun forget(address: String) = dao.deleteFor(address)
    suspend fun clearReadings() = dao.clearReadings()

    suspend fun addRule(address: String, deviceLabel: String, kind: SensorKind, op: SensorOp, threshold: Double) {
        dao.putRule(SensorRuleEntity(address = address, deviceLabel = deviceLabel, kind = kind.name, op = op.name, threshold = threshold, enabled = true))
    }

    suspend fun deleteRule(id: Long) = dao.deleteRule(id)
    suspend fun setRuleEnabled(id: Long, enabled: Boolean) = dao.setRuleEnabled(id, enabled)
}
