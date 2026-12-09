package com.dozelix.flotador.data.local

import com.dozelix.flotador.data.DedupKey
import com.dozelix.flotador.data.OperationType
import com.dozelix.flotador.data.UserTankRepository
import com.dozelix.flotador.data.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

class TelemetrySyncRepository(
    private val dao: FlotadorDao,
    private val db: FirebaseFirestore,
    private val userTankRepository: UserTankRepository,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private val syncMutex = Mutex()

    fun observeRecentReadings(userId: String): Flow<List<ReadingEntity>> =
        dao.observeRecentReadings(userId)

    fun observePendingSyncCount(userId: String): Flow<Int> =
        dao.observePendingSyncCount(userId)

    fun observeRecentCommands(userId: String): Flow<List<CommandLogEntity>> =
        dao.observeRecentCommands(userId)

    suspend fun recordTelemetry(
        userId: String,
        seq: Long,
        nivel: String,
        arriba: Boolean?,
        abajo: Boolean?,
        ledMode: String?,
        intervalMs: Int?,
        bufferedFromFlash: Boolean,
        uptimeMs: Long,
        recordedAtMillis: Long
    ): Boolean {
        val dedupKey = DedupKey.build(
            seq = seq,
            uptimeMs = uptimeMs,
            recordedAtMillis = recordedAtMillis,
            nivel = nivel
        )
        val entity = ReadingEntity(
            dedupKey = dedupKey,
            userId = userId,
            nivel = nivel,
            arriba = arriba,
            abajo = abajo,
            ledMode = ledMode,
            intervalMs = intervalMs,
            bufferedFromFlash = bufferedFromFlash,
            recordedAtMillis = recordedAtMillis,
            synced = false
        )
        val insertedRowId = dao.insertReadingIgnoreDuplicates(entity)
        return insertedRowId != -1L
    }

    suspend fun recordOutboundCommand(
        userId: String,
        seq: Long,
        command: String,
        value: String,
        status: String,
        detail: String,
        createdAtMillis: Long
    ) {
        dao.insertCommandLog(
            CommandLogEntity(
                userId = userId,
                seq = seq,
                command = command,
                value = value,
                status = status,
                detail = detail,
                createdAtMillis = createdAtMillis,
                respondedAtMillis = if (status == "PENDING") null else createdAtMillis
            )
        )
    }

    suspend fun recordCommandResponse(
        userId: String,
        seq: Long,
        status: String,
        detail: String,
        respondedAtMillis: Long
    ) {
        dao.updateCommandResult(
            userId = userId,
            seq = seq,
            status = status,
            detail = detail,
            respondedAtMillis = respondedAtMillis
        )
    }

    suspend fun syncPendingReadings(userId: String): Result<Int> = syncMutex.withLock {
        val currentUid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sesión no iniciada"))
        if (currentUid != userId) {
            return Result.failure(IllegalStateException("Usuario distinto"))
        }

        val pending = dao.getUnsyncedReadings(userId)
        if (pending.isEmpty()) return Result.success(0)

        var syncedCount = 0
        var latestSyncedLevel: String? = null

        for (item in pending) {
            val docPath = "users/$userId/readings/${item.dedupKey}"
            try {
                val payload = buildMap<String, Any> {
                    put("userId", userId)
                    put("dedupKey", item.dedupKey)
                    put("nivel", item.nivel)
                    item.arriba?.let { put("arriba", it) }
                    item.abajo?.let { put("abajo", it) }
                    put("bufferedFromFlash", item.bufferedFromFlash)
                    put("recordedAtMillis", item.recordedAtMillis)
                    put("syncedAt", FieldValue.serverTimestamp())
                }
                db.collection("users")
                    .document(userId)
                    .collection("readings")
                    .document(item.dedupKey)
                    .set(payload)
                    .await()

                dao.markReadingSynced(item.id, System.currentTimeMillis())
                latestSyncedLevel = item.nivel
                syncedCount++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, docPath)
                return Result.failure(e)
            }
        }

        if (latestSyncedLevel != null) {
            userTankRepository.updateTankStatus(userId, latestSyncedLevel)
        }
        dao.pruneOldSyncedReadings(userId)
        return Result.success(syncedCount)
    }
}
