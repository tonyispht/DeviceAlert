package io.github.tonyispht.devicealert.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import io.github.tonyispht.devicealert.core.SeenRecord
import kotlinx.coroutines.flow.Flow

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
)

fun SeenDeviceEntity.toRecord() = SeenRecord(address, name, title, firstSeenMillis, lastSeenMillis, minRssi, maxRssi, visits)

fun SeenRecord.toEntity() = SeenDeviceEntity(address, name, title, firstSeenMillis, lastSeenMillis, minRssi, maxRssi, visits)

@Dao
interface SeenDeviceDao {
    @Query("SELECT * FROM seen_devices ORDER BY lastSeenMillis DESC")
    fun observeAll(): Flow<List<SeenDeviceEntity>>

    @Query("SELECT * FROM seen_devices WHERE address IN (:addresses)")
    suspend fun get(addresses: List<String>): List<SeenDeviceEntity>

    @Query("SELECT COUNT(*) FROM seen_devices")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rows: List<SeenDeviceEntity>)

    @Query("DELETE FROM seen_devices")
    suspend fun clear()

    @Query("DELETE FROM seen_devices WHERE lastSeenMillis < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)

    @Query("DELETE FROM seen_devices WHERE address NOT IN (SELECT address FROM seen_devices ORDER BY lastSeenMillis DESC LIMIT :max)")
    suspend fun trimToCount(max: Int)
}
