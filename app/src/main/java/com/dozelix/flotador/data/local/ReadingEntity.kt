package com.dozelix.flotador.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "readings",
    indices = [
        Index(value = ["dedupKey"], unique = true),
        Index(value = ["userId", "synced"])
    ]
)
data class ReadingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dedupKey: String,
    val userId: String,
    val nivel: String,
    val arriba: Boolean?,
    val abajo: Boolean?,
    val ledMode: String?,
    val intervalMs: Int?,
    val bufferedFromFlash: Boolean,
    val recordedAtMillis: Long,
    val synced: Boolean = false,
    val syncedAtMillis: Long? = null
)
