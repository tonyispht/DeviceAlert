package io.github.tonyispht.devicealert.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import io.github.tonyispht.devicealert.core.CollectionRecord
import io.github.tonyispht.devicealert.core.SeenRecord
import kotlinx.coroutines.flow.Flow

/**
 * The device collection. It started as the "seen devices" cache and now keeps one row per device (or per group of
 * rotating-address devices) for as long as the retention limit allows.
 */
@Entity(tableName = "seen_devices")
data class SeenDeviceEntity(
    @PrimaryKey val address: String,
    val name: String?,
    val title: String?,
    val firstSeenMillis: Long,
    val lastSeenMillis: Long,
    val minRssi: Int,
    val maxRssi: Int,
    val visits: Int,
    val readName: String? = null,
    val model: String? = null,
    val vendor: String? = null,
    val type: String? = null,
    val category: String? = null,
    @ColumnInfo(defaultValue = "'UNKNOWN'") val addressKind: String = "UNKNOWN",
    @ColumnInfo(defaultValue = "0") val daysSeen: Int = 0,
    @ColumnInfo(defaultValue = "0") val sightings: Int = 0,
    @ColumnInfo(defaultValue = "0") val peakAtOnce: Int = 0,
    val clueMfr: String? = null,
    val clueServices: String? = null,
    val notes: String? = null,
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
)

/** One row per device per local calendar day: the sighting history. */
@Entity(tableName = "device_days", primaryKeys = ["address", "day"])
data class DeviceDayEntity(
    val address: String,
    /** Local calendar day number (days since 1970). */
    val day: Long,
    val sightings: Int,
    val maxRssi: Int,
)

/** Just enough of a row to decide what to delete. */
class PruneRow(val address: String, val favorite: Boolean, val lastSeenMillis: Long)

class DayBump(val address: String, val day: Long, val sightings: Int, val maxRssi: Int)

fun SeenDeviceEntity.toRecord() = SeenRecord(address, name, title, firstSeenMillis, lastSeenMillis, minRssi, maxRssi, visits)

fun SeenRecord.toEntity() = SeenDeviceEntity(address, name, title, firstSeenMillis, lastSeenMillis, minRssi, maxRssi, visits)

fun SeenDeviceEntity.toCollection() = CollectionRecord(
    address, name, readName, model, title, vendor, type, category, addressKind,
    firstSeenMillis, lastSeenMillis, minRssi, maxRssi, visits, daysSeen, sightings, peakAtOnce,
    clueMfr, clueServices, notes, favorite,
)

fun CollectionRecord.toEntity() = SeenDeviceEntity(
    address, name, title, firstSeenMillis, lastSeenMillis, minRssi, maxRssi, visits,
    readName, model, vendor, type, category, addressKind, daysSeen, sightings, peakAtOnce,
    clueMfr, clueServices, notes, favorite,
)

@Dao
abstract class SeenDeviceDao {
    @Query("SELECT * FROM seen_devices ORDER BY lastSeenMillis DESC")
    abstract fun observeAll(): Flow<List<SeenDeviceEntity>>

    @Query("SELECT * FROM seen_devices WHERE address IN (:addresses)")
    abstract suspend fun get(addresses: List<String>): List<SeenDeviceEntity>

    @Query("SELECT * FROM seen_devices WHERE address = :address")
    abstract suspend fun getOne(address: String): SeenDeviceEntity?

    @Query("SELECT * FROM seen_devices WHERE address = :address")
    abstract fun observeOne(address: String): Flow<SeenDeviceEntity?>

    @Query("SELECT COUNT(*) FROM seen_devices")
    abstract suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM seen_devices")
    abstract fun observeCount(): Flow<Int>

    @Query("UPDATE seen_devices SET readName = NULL, model = NULL")
    abstract suspend fun clearReadInfo()

    @Query(
        "INSERT INTO device_days (address, day, sightings, maxRssi) VALUES (:address, :day, :sightings, :maxRssi) " +
            "ON CONFLICT(address, day) DO UPDATE SET sightings = MAX(sightings, :sightings), maxRssi = MAX(maxRssi, :maxRssi)",
    )
    abstract suspend fun mergeDay(address: String, day: Long, sightings: Int, maxRssi: Int)

    @Query("SELECT * FROM seen_devices")
    abstract suspend fun allRows(): List<SeenDeviceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(rows: List<SeenDeviceEntity>)

    @Query("DELETE FROM seen_devices")
    abstract suspend fun clear()

    @Query("DELETE FROM device_days")
    abstract suspend fun clearDays()

    @Query("SELECT address, favorite, lastSeenMillis FROM seen_devices")
    abstract suspend fun pruneRows(): List<PruneRow>

    @Query("DELETE FROM seen_devices WHERE address IN (:addresses)")
    abstract suspend fun deleteRows(addresses: List<String>)

    @Query("DELETE FROM device_days WHERE address IN (:addresses)")
    abstract suspend fun deleteDaysFor(addresses: List<String>)

    @Query("UPDATE seen_devices SET notes = :notes WHERE address = :address")
    abstract suspend fun setNotes(address: String, notes: String?)

    @Query("UPDATE seen_devices SET favorite = :favorite WHERE address = :address")
    abstract suspend fun setFavorite(address: String, favorite: Boolean)

    @Query("UPDATE seen_devices SET readName = :readName, model = COALESCE(:model, model) WHERE address = :address")
    abstract suspend fun setReadInfo(address: String, readName: String?, model: String?)

    @Query("SELECT * FROM device_days WHERE address = :address ORDER BY day DESC")
    abstract fun observeDays(address: String): Flow<List<DeviceDayEntity>>

    @Query("SELECT * FROM device_days")
    abstract suspend fun allDays(): List<DeviceDayEntity>

    @Query(
        "INSERT INTO device_days (address, day, sightings, maxRssi) VALUES (:address, :day, :sightings, :maxRssi) " +
            "ON CONFLICT(address, day) DO UPDATE SET sightings = sightings + :sightings, maxRssi = MAX(maxRssi, :maxRssi)",
    )
    abstract suspend fun bumpDay(address: String, day: Long, sightings: Int, maxRssi: Int)

    /**
     * Reads the current rows for [addresses], lets [build] compute the new rows and day counts, and writes them,
     * all in one transaction so a flush cannot overwrite a note or favorite you just changed.
     */
    @Transaction
    open suspend fun applyBatch(
        addresses: List<String>,
        build: (Map<String, SeenDeviceEntity>) -> Pair<List<SeenDeviceEntity>, List<DayBump>>,
    ) {
        val old = addresses.chunked(400).flatMap { get(it) }.associateBy { it.address }
        val (rows, days) = build(old)
        rows.chunked(400).forEach { upsert(it) }
        days.forEach { bumpDay(it.address, it.day, it.sightings, it.maxRssi) }
    }

    /** Adds devices and days from a backup in one transaction. [build] gets what is stored and returns the rows to write. */
    @Transaction
    open suspend fun restore(
        addresses: List<String>,
        build: (Map<String, SeenDeviceEntity>) -> List<SeenDeviceEntity>,
        days: List<DayBump>,
    ) {
        val old = addresses.chunked(400).flatMap { get(it) }.associateBy { it.address }
        build(old).chunked(400).forEach { upsert(it) }
        days.forEach { mergeDay(it.address, it.day, it.sightings, it.maxRssi) }
    }
}
