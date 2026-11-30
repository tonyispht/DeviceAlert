package io.github.tonyispht.devicealert.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DetectionDao {
    @Query("SELECT * FROM detections ORDER BY timeMillis DESC, id DESC")
    fun observeAll(): Flow<List<DetectionEntity>>

    @Query("SELECT * FROM detections WHERE id = :id")
    suspend fun get(id: Long): DetectionEntity?

    @Insert
    suspend fun insert(entity: DetectionEntity): Long

    @Query("DELETE FROM detections")
    suspend fun clear()

    /** Keeps only the newest [max] rows. */
    @Query("DELETE FROM detections WHERE id NOT IN (SELECT id FROM detections ORDER BY timeMillis DESC, id DESC LIMIT :max)")
    suspend fun trimToCount(max: Int)

    @Query("DELETE FROM detections WHERE timeMillis < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long)
}
