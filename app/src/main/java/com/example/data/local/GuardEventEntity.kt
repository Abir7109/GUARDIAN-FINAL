package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "guard_events")
data class GuardEventEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val eventType: String,
    val note: String,
    val actorRole: String = "system",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val timestampMillis: Long = System.currentTimeMillis(),
    val syncStatus: String = "local",
)
