package io.github.tonyispht.devicealert.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * One place where the phone heard a device: at most one row per device per small square of ground. The position is
 * where the phone was when the signal was strongest there.
 */
@Entity(tableName = "device_spots", primaryKeys = ["address", "cellLat", "cellLon"])
data class SpotEntity(
    val address: String,
    val cellLat: Int,
    val cellLon: Int,
    val lat: Double,
    val lon: Double,
    val rssi: Int,
    val name: String?,
    val firstMillis: Long,
    val lastMillis: Long,
) {
    /** This spot with a later sighting of the same device in the same square folded in. */
    fun merge(newer: SpotEntity): SpotEntity {
        val stronger = newer.rssi > rssi
        return copy(
            lat = if (stronger) newer.lat else lat,
            lon = if (stronger) newer.lon else lon,
            rssi = maxOf(rssi, newer.rssi),
            name = newer.name ?: name,
            firstMillis = minOf(firstMillis, newer.firstMillis),
            lastMillis = maxOf(lastMillis, newer.lastMillis),
        )
    }
}

@Dao
interface SpotDao {
    @Query("SELECT * FROM device_spots ORDER BY lastMillis DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<SpotEntity>>

    @Query("SELECT * FROM device_spots WHERE address = :address ORDER BY lastMillis DESC")
    fun observeFor(address: String): Flow<List<SpotEntity>>

    @Query("SELECT * FROM device_spots WHERE address = :address AND cellLat = :cellLat AND cellLon = :cellLon")
    suspend fun get(address: String, cellLat: Int, cellLon: Int): SpotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(row: SpotEntity)

    @Transaction
    suspend fun addAll(rows: List<SpotEntity>) {
        for (row in rows) put(get(row.address, row.cellLat, row.cellLon)?.merge(row) ?: row)
    }

    @Query("DELETE FROM device_spots WHERE rowid NOT IN (SELECT rowid FROM device_spots ORDER BY lastMillis DESC LIMIT :max)")
    suspend fun trimToCount(max: Int)

    @Query("DELETE FROM device_spots WHERE lastMillis < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)

    /** Spots of devices the collection has since forgotten. */
    @Query("DELETE FROM device_spots WHERE lastMillis < :cutoff AND address NOT IN (SELECT address FROM seen_devices)")
    suspend fun deleteOrphans(cutoff: Long)

    @Query("DELETE FROM device_spots WHERE address = :address")
    suspend fun deleteFor(address: String)

    @Query("DELETE FROM device_spots")
    suspend fun clear()
}
