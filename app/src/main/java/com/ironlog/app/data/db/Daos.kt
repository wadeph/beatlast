package com.ironlog.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ExerciseDao {

    @Query("SELECT * FROM exercises WHERE deleted = 0 ORDER BY name COLLATE NOCASE")
    fun observeActive(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercises WHERE deleted = 0 ORDER BY name COLLATE NOCASE")
    suspend fun getActive(): List<ExerciseEntity>

    @Query("SELECT * FROM exercises WHERE id = :id")
    suspend fun getById(id: String): ExerciseEntity?

    @Query("SELECT * FROM exercises")
    suspend fun getAllIncludingDeleted(): List<ExerciseEntity>

    @Upsert
    suspend fun upsert(entity: ExerciseEntity)

    @Upsert
    suspend fun upsertAll(entities: List<ExerciseEntity>)

    @Query("SELECT COUNT(*) FROM exercises WHERE deleted = 0")
    suspend fun countActive(): Int
}

@Dao
interface RoutineDao {

    @Query("SELECT * FROM routines WHERE deleted = 0 ORDER BY position, name")
    fun observeActive(): Flow<List<RoutineEntity>>

    @Query("SELECT * FROM routines WHERE deleted = 0 ORDER BY position, name")
    suspend fun getActive(): List<RoutineEntity>

    @Query("SELECT * FROM routines WHERE id = :id")
    suspend fun getById(id: String): RoutineEntity?

    @Query("SELECT * FROM routines")
    suspend fun getAllIncludingDeleted(): List<RoutineEntity>

    @Upsert
    suspend fun upsert(entity: RoutineEntity)

    @Upsert
    suspend fun upsertAll(entities: List<RoutineEntity>)

    @Query("SELECT COUNT(*) FROM routines WHERE deleted = 0")
    suspend fun countActive(): Int
}

@Dao
interface RoutineExerciseDao {

    @Query("SELECT * FROM routine_exercises WHERE routineId = :routineId AND deleted = 0 ORDER BY position")
    fun observeForRoutine(routineId: String): Flow<List<RoutineExerciseEntity>>

    @Query("SELECT * FROM routine_exercises WHERE routineId = :routineId AND deleted = 0 ORDER BY position")
    suspend fun getForRoutine(routineId: String): List<RoutineExerciseEntity>

    @Query("SELECT * FROM routine_exercises WHERE deleted = 0 ORDER BY routineId, position")
    fun observeAll(): Flow<List<RoutineExerciseEntity>>

    @Query("SELECT * FROM routine_exercises")
    suspend fun getAllIncludingDeleted(): List<RoutineExerciseEntity>

    @Query("SELECT * FROM routine_exercises WHERE id = :id")
    suspend fun getById(id: String): RoutineExerciseEntity?

    @Upsert
    suspend fun upsert(entity: RoutineExerciseEntity)

    @Upsert
    suspend fun upsertAll(entities: List<RoutineExerciseEntity>)
}

@Dao
interface SessionDao {

    @Query("SELECT * FROM sessions WHERE deleted = 0 AND finishedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    fun observeInProgress(): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE deleted = 0 AND finishedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    suspend fun getInProgress(): SessionEntity?

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun getById(id: String): SessionEntity?

    @Query("SELECT * FROM sessions WHERE id = :id")
    fun observeById(id: String): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE deleted = 0 AND finishedAt IS NOT NULL ORDER BY startedAt DESC")
    fun observeFinished(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE deleted = 0 AND finishedAt IS NOT NULL ORDER BY startedAt DESC")
    suspend fun getFinished(): List<SessionEntity>

    @Query("SELECT * FROM sessions WHERE deleted = 0 ORDER BY startedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions")
    suspend fun getAllIncludingDeleted(): List<SessionEntity>

    @Upsert
    suspend fun upsert(entity: SessionEntity)

    @Upsert
    suspend fun upsertAll(entities: List<SessionEntity>)

    @Query("SELECT COUNT(*) FROM sessions WHERE deleted = 0")
    suspend fun countActive(): Int
}

@Dao
interface SessionExerciseDao {

    @Query("SELECT * FROM session_exercises WHERE sessionId = :sessionId AND deleted = 0 ORDER BY position")
    fun observeForSession(sessionId: String): Flow<List<SessionExerciseEntity>>

    @Query("SELECT * FROM session_exercises WHERE sessionId = :sessionId AND deleted = 0 ORDER BY position")
    suspend fun getForSession(sessionId: String): List<SessionExerciseEntity>

    @Query("SELECT * FROM session_exercises WHERE deleted = 0")
    suspend fun getAllActive(): List<SessionExerciseEntity>

    @Query("SELECT * FROM session_exercises")
    suspend fun getAllIncludingDeleted(): List<SessionExerciseEntity>

    @Query("SELECT * FROM session_exercises WHERE id = :id")
    suspend fun getById(id: String): SessionExerciseEntity?

    @Upsert
    suspend fun upsert(entity: SessionExerciseEntity)

    @Upsert
    suspend fun upsertAll(entities: List<SessionExerciseEntity>)
}

@Dao
interface SetDao {

    @Query("SELECT * FROM sets WHERE sessionId = :sessionId AND deleted = 0 ORDER BY sessionExerciseId, position")
    fun observeForSession(sessionId: String): Flow<List<SetEntity>>

    @Query("SELECT * FROM sets WHERE sessionId = :sessionId AND deleted = 0 ORDER BY sessionExerciseId, position")
    suspend fun getForSession(sessionId: String): List<SetEntity>

    @Query("SELECT * FROM sets WHERE sessionExerciseId = :sessionExerciseId AND deleted = 0 ORDER BY position")
    suspend fun getForSessionExercise(sessionExerciseId: String): List<SetEntity>

    @Query("SELECT * FROM sets WHERE deleted = 0")
    suspend fun getAllActive(): List<SetEntity>

    @Query("SELECT * FROM sets")
    suspend fun getAllIncludingDeleted(): List<SetEntity>

    @Query("SELECT * FROM sets WHERE id = :id")
    suspend fun getById(id: String): SetEntity?

    @Upsert
    suspend fun upsert(entity: SetEntity)

    @Upsert
    suspend fun upsertAll(entities: List<SetEntity>)

    @Query("SELECT COUNT(*) FROM sets WHERE deleted = 0")
    suspend fun countActive(): Int
}

@Dao
interface PrefsDao {

    @Query("SELECT * FROM prefs WHERE id = 'prefs'")
    fun observe(): Flow<PrefsEntity?>

    @Query("SELECT * FROM prefs WHERE id = 'prefs'")
    suspend fun get(): PrefsEntity?

    @Upsert
    suspend fun upsert(entity: PrefsEntity)
}

@Dao
interface ConflictDao {

    @Query("SELECT * FROM conflicts WHERE resolved = 0 AND deleted = 0 ORDER BY detectedAt DESC")
    fun observeUnresolved(): Flow<List<ConflictEntity>>

    @Query("SELECT * FROM conflicts WHERE resolved = 0 AND deleted = 0")
    suspend fun getUnresolved(): List<ConflictEntity>

    @Query("SELECT * FROM conflicts")
    suspend fun getAllIncludingDeleted(): List<ConflictEntity>

    @Query("SELECT * FROM conflicts WHERE id = :id")
    suspend fun getById(id: String): ConflictEntity?

    @Upsert
    suspend fun upsert(entity: ConflictEntity)

    @Upsert
    suspend fun upsertAll(entities: List<ConflictEntity>)
}
