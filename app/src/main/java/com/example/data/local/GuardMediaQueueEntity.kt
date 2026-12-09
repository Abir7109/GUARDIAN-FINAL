package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

object GuardMediaQueueStatus {
    const val PENDING = "pending"
    const val UPLOADED = "uploaded"
    const val LINK_SENT = "link_sent"
    const val FAILED = "failed"
}

@Entity(tableName = "guard_media_queue", indices = [Index("status")])
data class GuardMediaQueueEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val incidentId: String,
    val recipient: String = "",
    val rearPath: String? = null,
    val frontPath: String? = null,
    val capturedAtMillis: Long = System.currentTimeMillis(),
    val status: String = GuardMediaQueueStatus.PENDING,
    val viewUrl: String? = null,
    val attempts: Int = 0,
    val lastError: String? = null,
)
