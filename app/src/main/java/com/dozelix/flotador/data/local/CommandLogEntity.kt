package com.dozelix.flotador.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "command_logs",
    indices = [
        Index(value = ["userId", "seq"])
    ]
)
data class CommandLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: String,
    val seq: Long,
    val command: String,
    val value: String,
    val status: String, // PENDING, ACK, ERR, NO_LINK
    val detail: String = "",
    val createdAtMillis: Long,
    val respondedAtMillis: Long? = null
)
