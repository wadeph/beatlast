package com.ironlog.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Sync bookkeeping columns shared by every synced table.
 *
 * [rev] grows with every local write; [revId] is the globally unique id of the current
 * revision; [syncedRevId] is the revision last known to match Drive (the merge base).
 */
@Serializable
data class SyncMeta(
    @ColumnInfo(name = "rev") val rev: Long = 1L,
    @ColumnInfo(name = "rev_id") val revId: String = "",
    @ColumnInfo(name = "synced_rev_id") val syncedRevId: String = "",
    @ColumnInfo(name = "updated_at") val updatedAt: Long = 0L,
    @ColumnInfo(name = "device_id") val deviceId: String = "",
    @ColumnInfo(name = "deleted") val deleted: Boolean = false
)

@Serializable
@Entity(tableName = "exercises", indices = [Index("name")])
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val name: String,
    val primaryMuscle: String,
    val isCustom: Boolean,
    val isBodyweight: Boolean = false,
    val notes: String = "",
    @androidx.room.Embedded val sync: SyncMeta = SyncMeta()
)

@Serializable
@Entity(tableName = "routines")
data class RoutineEntity(
    @PrimaryKey val id: String,
    val name: String,
    val position: Int = 0,
    val notes: String = "",
    @androidx.room.Embedded val sync: SyncMeta = SyncMeta()
)

@Serializable
@Entity(
    tableName = "routine_exercises",
    indices = [Index("routineId"), Index("exerciseId")],
    foreignKeys = [
        ForeignKey(
            entity = RoutineEntity::class,
            parentColumns = ["id"],
            childColumns = ["routineId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class RoutineExerciseEntity(
    @PrimaryKey val id: String,
    val routineId: String,
    val exerciseId: String,
    val position: Int,
    val workingSets: Int,
    val repMin: Int,
    val repMax: Int,
    val restSeconds: Int,
    val incrementKg: Double,
    val notes: String = "",
    @androidx.room.Embedded val sync: SyncMeta = SyncMeta()
)

@Serializable
@Entity(tableName = "sessions", indices = [Index("startedAt"), Index("routineId")])
data class SessionEntity(
    @PrimaryKey val id: String,
    val routineId: String?,
    val routineName: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val notes: String = "",
    /** Wall-clock millis at which the running rest timer expires; null when idle. */
    val restEndsAt: Long? = null,
    val restTotalSeconds: Int = 0,
    val restExerciseName: String? = null,
    @androidx.room.Embedded val sync: SyncMeta = SyncMeta()
) {
    val isInProgress: Boolean get() = finishedAt == null
}

@Serializable
@Entity(
    tableName = "session_exercises",
    indices = [Index("sessionId"), Index("exerciseId")],
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class SessionExerciseEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val exerciseId: String,
    /** Snapshot of the exercise name so history survives an exercise being renamed. */
    val exerciseName: String,
    val primaryMuscle: String,
    val isBodyweight: Boolean,
    val position: Int,
    val plannedSets: Int,
    val repMin: Int,
    val repMax: Int,
    val restSeconds: Int,
    val incrementKg: Double,
    val skipped: Boolean = false,
    @androidx.room.Embedded val sync: SyncMeta = SyncMeta()
)

@Serializable
@Entity(
    tableName = "sets",
    indices = [Index("sessionId"), Index("sessionExerciseId"), Index("exerciseId")],
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = SessionExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionExerciseId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class SetEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val sessionExerciseId: String,
    val exerciseId: String,
    val position: Int,
    val type: String,
    /** Always stored in kilograms; the UI converts for display. */
    val weightKg: Double,
    val reps: Int,
    val rir: Int?,
    val completed: Boolean,
    val completedAt: Long?,
    @androidx.room.Embedded val sync: SyncMeta = SyncMeta()
)

@Serializable
@Entity(tableName = "prefs")
data class PrefsEntity(
    @PrimaryKey val id: String = PREFS_ID,
    val unit: String = "KG",
    val progressionCueEnabled: Boolean = true,
    val defaultIncrementKg: Double = 2.5,
    val defaultRestSeconds: Int = 120,
    val syncEnabled: Boolean = false,
    val accountEmail: String? = null,
    val lastSyncAt: Long? = null,
    val lastSyncStatus: String = "NEVER",
    val lastSyncMessage: String = "",
    @androidx.room.Embedded val sync: SyncMeta = SyncMeta()
) {
    companion object {
        const val PREFS_ID = "prefs"
    }
}

/**
 * A pending conflict awaiting the user's choice. Kept as its own table so both versions
 * survive until the user picks one.
 *
 * [payloadJson] holds the whole [com.ironlog.app.sync.ConflictPayload]; which version counts
 * as "mine" depends on the device reading it, so it is resolved at read time.
 */
@Serializable
@Entity(tableName = "conflicts", indices = [Index(value = ["collection", "recordId"], unique = true)])
data class ConflictEntity(
    @PrimaryKey val id: String,
    val collection: String,
    val recordId: String,
    val payloadJson: String,
    val detectedAt: Long,
    val resolved: Boolean = false,
    @androidx.room.Embedded val sync: SyncMeta = SyncMeta()
)
