package com.noop.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Reads and writes the strength log ([LiftSessionRow], [LiftSetEntity], [LiftExerciseRow]). */
@Dao
interface LiftDao {
    @Query("SELECT * FROM liftSession ORDER BY startTs DESC")
    fun sessions(): Flow<List<LiftSessionRow>>

    @Query("SELECT * FROM liftSet ORDER BY sessionId, ord")
    fun sets(): Flow<List<LiftSetEntity>>

    @Query("SELECT * FROM liftExercise ORDER BY lastUsedTs DESC, name")
    fun exercises(): Flow<List<LiftExerciseRow>>

    /** The session that was never finished, if one is left from before the app was closed. */
    @Query("SELECT * FROM liftSession WHERE endTs IS NULL AND startTs >= :since ORDER BY startTs DESC LIMIT 1")
    suspend fun open(since: Long): LiftSessionRow?

    /** Sessions that were started before [before] and never finished. */
    @Query("SELECT * FROM liftSession WHERE endTs IS NULL AND startTs < :before")
    suspend fun left(before: Long): List<LiftSessionRow>

    @Query("SELECT * FROM liftSet WHERE sessionId = :sessionId ORDER BY ord")
    suspend fun setsOf(sessionId: String): List<LiftSetEntity>

    @Query("SELECT * FROM liftSet WHERE exercise = :exercise AND isWarmup = 0 ORDER BY endTs DESC LIMIT 1")
    suspend fun lastSet(exercise: String): LiftSetEntity?

    @Query("SELECT id FROM liftExercise WHERE deviceId = :deviceId AND name = :name")
    suspend fun exerciseId(deviceId: String, name: String): String?

    @Upsert suspend fun put(session: LiftSessionRow)
    @Upsert suspend fun put(set: LiftSetEntity)
    @Upsert suspend fun put(exercise: LiftExerciseRow)

    @Query("DELETE FROM liftSet WHERE id = :id")
    suspend fun deleteSet(id: String)

    @Query("DELETE FROM liftSet WHERE sessionId = :sessionId")
    suspend fun deleteSets(sessionId: String)

    @Query("DELETE FROM liftSession WHERE id = :id")
    suspend fun deleteSession(id: String)

    @Transaction
    suspend fun delete(sessionId: String) {
        deleteSets(sessionId)
        deleteSession(sessionId)
    }
}
