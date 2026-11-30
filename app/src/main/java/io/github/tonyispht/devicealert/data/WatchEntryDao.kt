package io.github.tonyispht.devicealert.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchEntryDao {
    @Query("SELECT * FROM watch_entries ORDER BY label COLLATE NOCASE, id")
    fun observeAll(): Flow<List<WatchEntryEntity>>

    @Query("SELECT * FROM watch_entries WHERE id = :id")
    suspend fun get(id: Long): WatchEntryEntity?

    @Insert
    suspend fun insert(entity: WatchEntryEntity): Long

    @Update
    suspend fun update(entity: WatchEntryEntity)

    @Query("DELETE FROM watch_entries WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE watch_entries SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)
}
