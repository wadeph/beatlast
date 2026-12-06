package com.ironlog.app.data

import com.ironlog.app.data.db.ExerciseEntity
import com.ironlog.app.data.db.PrefsEntity
import com.ironlog.app.data.db.RoutineEntity
import com.ironlog.app.data.db.RoutineExerciseEntity
import com.ironlog.app.data.db.SessionEntity
import com.ironlog.app.data.db.SessionExerciseEntity
import com.ironlog.app.data.db.SetEntity
import kotlinx.serialization.Serializable

/**
 * Manual backup file. Deliberately separate from the sync document so a backup can be kept
 * as an independent copy and restored without touching Drive.
 */
@Serializable
data class BackupFile(
    val format: String = FORMAT,
    val exportedAt: Long,
    val deviceId: String,
    val exercises: List<ExerciseEntity>,
    val routines: List<RoutineEntity>,
    val routineExercises: List<RoutineExerciseEntity>,
    val sessions: List<SessionEntity>,
    val sessionExercises: List<SessionExerciseEntity>,
    val sets: List<SetEntity>,
    val prefs: PrefsEntity? = null
) {
    companion object {
        const val FORMAT = "ironlog-backup-v1"
    }
}
