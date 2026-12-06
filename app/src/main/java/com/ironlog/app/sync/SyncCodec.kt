package com.ironlog.app.sync

import com.ironlog.app.data.db.ConflictEntity
import com.ironlog.app.data.db.ExerciseEntity
import com.ironlog.app.data.db.PrefsEntity
import com.ironlog.app.data.db.RoutineEntity
import com.ironlog.app.data.db.RoutineExerciseEntity
import com.ironlog.app.data.db.SessionEntity
import com.ironlog.app.data.db.SessionExerciseEntity
import com.ironlog.app.data.db.SetEntity
import com.ironlog.app.data.db.SyncMeta
import kotlinx.serialization.Serializable

/**
 * Wire payloads. Kept separate from Room entities so the on-Drive format is explicit and
 * versioned independently of the database schema.
 */
@Serializable
data class ExercisePayload(
    val name: String,
    val primaryMuscle: String,
    val isCustom: Boolean,
    val isBodyweight: Boolean,
    val notes: String
)

@Serializable
data class RoutinePayload(
    val name: String,
    val position: Int,
    val notes: String
)

@Serializable
data class RoutineExercisePayload(
    val routineId: String,
    val exerciseId: String,
    val position: Int,
    val workingSets: Int,
    val repMin: Int,
    val repMax: Int,
    val restSeconds: Int,
    val incrementKg: Double,
    val notes: String
)

@Serializable
data class SessionPayload(
    val routineId: String?,
    val routineName: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val notes: String
)

@Serializable
data class SessionExercisePayload(
    val sessionId: String,
    val exerciseId: String,
    val exerciseName: String,
    val primaryMuscle: String,
    val isBodyweight: Boolean,
    val position: Int,
    val plannedSets: Int,
    val repMin: Int,
    val repMax: Int,
    val restSeconds: Int,
    val incrementKg: Double,
    val skipped: Boolean
)

@Serializable
data class SetPayload(
    val sessionId: String,
    val sessionExerciseId: String,
    val exerciseId: String,
    val position: Int,
    val type: String,
    val weightKg: Double,
    val reps: Int,
    val rir: Int?,
    val completed: Boolean,
    val completedAt: Long?
)

@Serializable
data class PrefsPayload(
    val unit: String,
    val progressionCueEnabled: Boolean,
    val defaultIncrementKg: Double,
    val defaultRestSeconds: Int
)

/** Converts between Room entities and sync records, one function pair per collection. */
object SyncCodec {

    private fun metaOf(record: SyncRecord, syncedRevId: String) = SyncMeta(
        rev = record.rev,
        revId = record.revId,
        syncedRevId = syncedRevId,
        updatedAt = record.updatedAt,
        deviceId = record.deviceId,
        deleted = record.deleted
    )

    // ---- exercises ----

    fun encodeExercise(entity: ExerciseEntity): SyncRecord = SyncRecord(
        id = entity.id,
        rev = entity.sync.rev,
        revId = entity.sync.revId,
        updatedAt = entity.sync.updatedAt,
        deleted = entity.sync.deleted,
        deviceId = entity.sync.deviceId,
        payload = SyncJson.encode(
            ExercisePayload.serializer(),
            ExercisePayload(
                entity.name,
                entity.primaryMuscle,
                entity.isCustom,
                entity.isBodyweight,
                entity.notes
            )
        )
    )

    fun decodeExercise(record: SyncRecord, syncedRevId: String): ExerciseEntity {
        val p = SyncJson.decode(ExercisePayload.serializer(), record.payload)
        return ExerciseEntity(
            id = record.id,
            name = p.name,
            primaryMuscle = p.primaryMuscle,
            isCustom = p.isCustom,
            isBodyweight = p.isBodyweight,
            notes = p.notes,
            sync = metaOf(record, syncedRevId)
        )
    }

    // ---- routines ----

    fun encodeRoutine(entity: RoutineEntity): SyncRecord = SyncRecord(
        id = entity.id,
        rev = entity.sync.rev,
        revId = entity.sync.revId,
        updatedAt = entity.sync.updatedAt,
        deleted = entity.sync.deleted,
        deviceId = entity.sync.deviceId,
        payload = SyncJson.encode(
            RoutinePayload.serializer(),
            RoutinePayload(entity.name, entity.position, entity.notes)
        )
    )

    fun decodeRoutine(record: SyncRecord, syncedRevId: String): RoutineEntity {
        val p = SyncJson.decode(RoutinePayload.serializer(), record.payload)
        return RoutineEntity(
            id = record.id,
            name = p.name,
            position = p.position,
            notes = p.notes,
            sync = metaOf(record, syncedRevId)
        )
    }

    // ---- routine exercises ----

    fun encodeRoutineExercise(entity: RoutineExerciseEntity): SyncRecord = SyncRecord(
        id = entity.id,
        rev = entity.sync.rev,
        revId = entity.sync.revId,
        updatedAt = entity.sync.updatedAt,
        deleted = entity.sync.deleted,
        deviceId = entity.sync.deviceId,
        payload = SyncJson.encode(
            RoutineExercisePayload.serializer(),
            RoutineExercisePayload(
                entity.routineId,
                entity.exerciseId,
                entity.position,
                entity.workingSets,
                entity.repMin,
                entity.repMax,
                entity.restSeconds,
                entity.incrementKg,
                entity.notes
            )
        )
    )

    fun decodeRoutineExercise(record: SyncRecord, syncedRevId: String): RoutineExerciseEntity {
        val p = SyncJson.decode(RoutineExercisePayload.serializer(), record.payload)
        return RoutineExerciseEntity(
            id = record.id,
            routineId = p.routineId,
            exerciseId = p.exerciseId,
            position = p.position,
            workingSets = p.workingSets,
            repMin = p.repMin,
            repMax = p.repMax,
            restSeconds = p.restSeconds,
            incrementKg = p.incrementKg,
            notes = p.notes,
            sync = metaOf(record, syncedRevId)
        )
    }

    // ---- sessions ----

    fun encodeSession(entity: SessionEntity): SyncRecord = SyncRecord(
        id = entity.id,
        rev = entity.sync.rev,
        revId = entity.sync.revId,
        updatedAt = entity.sync.updatedAt,
        deleted = entity.sync.deleted,
        deviceId = entity.sync.deviceId,
        payload = SyncJson.encode(
            SessionPayload.serializer(),
            SessionPayload(
                entity.routineId,
                entity.routineName,
                entity.startedAt,
                entity.finishedAt,
                entity.notes
            )
        )
    )

    fun decodeSession(record: SyncRecord, syncedRevId: String): SessionEntity {
        val p = SyncJson.decode(SessionPayload.serializer(), record.payload)
        return SessionEntity(
            id = record.id,
            routineId = p.routineId,
            routineName = p.routineName,
            startedAt = p.startedAt,
            finishedAt = p.finishedAt,
            notes = p.notes,
            sync = metaOf(record, syncedRevId)
        )
    }

    // ---- session exercises ----

    fun encodeSessionExercise(entity: SessionExerciseEntity): SyncRecord = SyncRecord(
        id = entity.id,
        rev = entity.sync.rev,
        revId = entity.sync.revId,
        updatedAt = entity.sync.updatedAt,
        deleted = entity.sync.deleted,
        deviceId = entity.sync.deviceId,
        payload = SyncJson.encode(
            SessionExercisePayload.serializer(),
            SessionExercisePayload(
                entity.sessionId,
                entity.exerciseId,
                entity.exerciseName,
                entity.primaryMuscle,
                entity.isBodyweight,
                entity.position,
                entity.plannedSets,
                entity.repMin,
                entity.repMax,
                entity.restSeconds,
                entity.incrementKg,
                entity.skipped
            )
        )
    )

    fun decodeSessionExercise(record: SyncRecord, syncedRevId: String): SessionExerciseEntity {
        val p = SyncJson.decode(SessionExercisePayload.serializer(), record.payload)
        return SessionExerciseEntity(
            id = record.id,
            sessionId = p.sessionId,
            exerciseId = p.exerciseId,
            exerciseName = p.exerciseName,
            primaryMuscle = p.primaryMuscle,
            isBodyweight = p.isBodyweight,
            position = p.position,
            plannedSets = p.plannedSets,
            repMin = p.repMin,
            repMax = p.repMax,
            restSeconds = p.restSeconds,
            incrementKg = p.incrementKg,
            skipped = p.skipped,
            sync = metaOf(record, syncedRevId)
        )
    }

    // ---- sets ----

    fun encodeSet(entity: SetEntity): SyncRecord = SyncRecord(
        id = entity.id,
        rev = entity.sync.rev,
        revId = entity.sync.revId,
        updatedAt = entity.sync.updatedAt,
        deleted = entity.sync.deleted,
        deviceId = entity.sync.deviceId,
        payload = SyncJson.encode(
            SetPayload.serializer(),
            SetPayload(
                entity.sessionId,
                entity.sessionExerciseId,
                entity.exerciseId,
                entity.position,
                entity.type,
                entity.weightKg,
                entity.reps,
                entity.rir,
                entity.completed,
                entity.completedAt
            )
        )
    )

    fun decodeSet(record: SyncRecord, syncedRevId: String): SetEntity {
        val p = SyncJson.decode(SetPayload.serializer(), record.payload)
        return SetEntity(
            id = record.id,
            sessionId = p.sessionId,
            sessionExerciseId = p.sessionExerciseId,
            exerciseId = p.exerciseId,
            position = p.position,
            type = p.type,
            weightKg = p.weightKg,
            reps = p.reps,
            rir = p.rir,
            completed = p.completed,
            completedAt = p.completedAt,
            sync = metaOf(record, syncedRevId)
        )
    }

    // ---- prefs ----

    fun encodePrefs(entity: PrefsEntity): SyncRecord = SyncRecord(
        id = entity.id,
        rev = entity.sync.rev,
        revId = entity.sync.revId,
        updatedAt = entity.sync.updatedAt,
        deleted = entity.sync.deleted,
        deviceId = entity.sync.deviceId,
        payload = SyncJson.encode(
            PrefsPayload.serializer(),
            PrefsPayload(
                entity.unit,
                entity.progressionCueEnabled,
                entity.defaultIncrementKg,
                entity.defaultRestSeconds
            )
        )
    )

    fun decodePrefs(record: SyncRecord, syncedRevId: String): PrefsEntity {
        val p = SyncJson.decode(PrefsPayload.serializer(), record.payload)
        return PrefsEntity(
            id = record.id,
            unit = p.unit,
            progressionCueEnabled = p.progressionCueEnabled,
            defaultIncrementKg = p.defaultIncrementKg,
            defaultRestSeconds = p.defaultRestSeconds,
            sync = metaOf(record, syncedRevId)
        )
    }

    // ---- conflicts ----

    fun encodeConflict(entity: ConflictEntity): SyncRecord {
        val payload = SyncJson.json.decodeFromString(ConflictPayload.serializer(), entity.payloadJson)
        return SyncRecord(
            id = entity.id,
            rev = entity.sync.rev,
            revId = entity.sync.revId,
            updatedAt = entity.sync.updatedAt,
            deleted = entity.sync.deleted,
            deviceId = entity.sync.deviceId,
            payload = SyncJson.encode(ConflictPayload.serializer(), payload)
        )
    }

    fun decodeConflict(record: SyncRecord, syncedRevId: String): ConflictEntity {
        val payload = SyncJson.decode(ConflictPayload.serializer(), record.payload)
        return ConflictEntity(
            id = record.id,
            collection = payload.collection,
            recordId = payload.recordId,
            payloadJson = SyncJson.json.encodeToString(ConflictPayload.serializer(), payload),
            detectedAt = record.updatedAt,
            resolved = false,
            sync = metaOf(record, syncedRevId)
        )
    }
}
