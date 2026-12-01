package com.dozelix.flotador.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FlotadorDao {

    @Query("SELECT * FROM readings WHERE userId = :userId ORDER BY recordedAtMillis DESC LIMIT 100")
    fun observeRecentReadings(userId: String): Flow<List<ReadingEntity>>

    @Query("SELECT COUNT(*) FROM readings WHERE userId = :userId AND synced = 0")
    fun observePendingSyncCount(userId: String): Flow<Int>

    @Query("SELECT * FROM readings WHERE userId = :userId AND synced = 0 ORDER BY recordedAtMillis ASC LIMIT 50")
    suspend fun getUnsyncedReadings(userId: String): List<ReadingEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertReadingIgnoreDuplicates(reading: ReadingEntity): Long

    @Query("UPDATE readings SET synced = 1, syncedAtMillis = :syncedAtMillis WHERE id = :id")
    suspend fun markReadingSynced(id: Long, syncedAtMillis: Long)

    @Query("DELETE FROM readings WHERE userId = :userId AND synced = 1 AND id NOT IN (SELECT id FROM readings WHERE userId = :userId ORDER BY recordedAtMillis DESC LIMIT 200)")
    suspend fun pruneOldSyncedReadings(userId: String)

    @Query("SELECT * FROM command_logs WHERE userId = :userId ORDER BY createdAtMillis DESC LIMIT 60")
    fun observeRecentCommands(userId: String): Flow<List<CommandLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCommandLog(log: CommandLogEntity): Long

    @Query("UPDATE command_logs SET status = :status, detail = :detail, respondedAtMillis = :respondedAtMillis WHERE userId = :userId AND seq = :seq")
    suspend fun updateCommandResult(
        userId: String,
        seq: Long,
        status: String,
        detail: String,
        respondedAtMillis: Long
    )
}
