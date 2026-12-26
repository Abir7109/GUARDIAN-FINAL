package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GuardEventDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: GuardEventEntity)

    @Query("SELECT * FROM guard_events ORDER BY timestampMillis DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<GuardEventEntity>>

    @Query("SELECT COUNT(*) FROM guard_events")
    suspend fun count(): Int

    @Query("DELETE FROM guard_events")
    suspend fun clear()

    @Query("UPDATE guard_events SET latitude = NULL, longitude = NULL WHERE latitude IS NOT NULL OR longitude IS NOT NULL")
    suspend fun clearLocationCoordinates()
}
