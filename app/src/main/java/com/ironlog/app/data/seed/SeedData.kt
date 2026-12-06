package com.ironlog.app.data.seed

import com.ironlog.app.data.db.ExerciseEntity
import com.ironlog.app.data.db.RoutineEntity
import com.ironlog.app.data.db.RoutineExerciseEntity
import com.ironlog.app.domain.MuscleGroup
import java.util.UUID

/**
 * Built-in exercise library plus an editable example routine (Push / Pull / Legs).
 *
 * Ids are deterministic so a fresh install on a second device recognises the same built-in
 * exercises and can merge them without creating duplicates.
 */
object SeedData {

    private fun exercise(id: String, name: String, muscle: MuscleGroup, bodyweight: Boolean = false) =
        ExerciseEntity(
            id = "builtin:$id",
            name = name,
            primaryMuscle = muscle.name,
            isCustom = false,
            isBodyweight = bodyweight
        )

    val builtinExercises: List<ExerciseEntity> = listOf(
        exercise("bench-press", "Barbell Bench Press", MuscleGroup.CHEST),
        exercise("incline-db-press", "Incline Dumbbell Press", MuscleGroup.CHEST),
        exercise("cable-fly", "Cable Fly", MuscleGroup.CHEST),
        exercise("push-up", "Push-Up", MuscleGroup.CHEST, bodyweight = true),
        exercise("overhead-press", "Overhead Press", MuscleGroup.SHOULDERS),
        exercise("lateral-raise", "Lateral Raise", MuscleGroup.SHOULDERS),
        exercise("rear-delt-fly", "Rear Delt Fly", MuscleGroup.SHOULDERS),
        exercise("pull-up", "Pull-Up", MuscleGroup.BACK, bodyweight = true),
        exercise("chin-up", "Chin-Up", MuscleGroup.BACK, bodyweight = true),
        exercise("barbell-row", "Barbell Row", MuscleGroup.BACK),
        exercise("lat-pulldown", "Lat Pulldown", MuscleGroup.BACK),
        exercise("seated-cable-row", "Seated Cable Row", MuscleGroup.BACK),
        exercise("barbell-curl", "Barbell Curl", MuscleGroup.BICEPS),
        exercise("hammer-curl", "Hammer Curl", MuscleGroup.BICEPS),
        exercise("triceps-pushdown", "Triceps Pushdown", MuscleGroup.TRICEPS),
        exercise("skullcrusher", "Skullcrusher", MuscleGroup.TRICEPS),
        exercise("dip", "Dip", MuscleGroup.TRICEPS, bodyweight = true),
        exercise("wrist-curl", "Wrist Curl", MuscleGroup.FOREARMS),
        exercise("back-squat", "Back Squat", MuscleGroup.QUADS),
        exercise("leg-press", "Leg Press", MuscleGroup.QUADS),
        exercise("leg-extension", "Leg Extension", MuscleGroup.QUADS),
        exercise("walking-lunge", "Walking Lunge", MuscleGroup.QUADS),
        exercise("romanian-deadlift", "Romanian Deadlift", MuscleGroup.HAMSTRINGS),
        exercise("leg-curl", "Leg Curl", MuscleGroup.HAMSTRINGS),
        exercise("hip-thrust", "Hip Thrust", MuscleGroup.GLUTES),
        exercise("glute-bridge", "Glute Bridge", MuscleGroup.GLUTES, bodyweight = true),
        exercise("standing-calf-raise", "Standing Calf Raise", MuscleGroup.CALVES),
        exercise("seated-calf-raise", "Seated Calf Raise", MuscleGroup.CALVES),
        exercise("hanging-leg-raise", "Hanging Leg Raise", MuscleGroup.CORE, bodyweight = true),
        exercise("cable-crunch", "Cable Crunch", MuscleGroup.CORE),
        exercise("plank", "Plank", MuscleGroup.CORE, bodyweight = true),
        exercise("deadlift", "Deadlift", MuscleGroup.FULL_BODY)
    )

    private const val PUSH_ROUTINE = "seed:routine-push"
    private const val PULL_ROUTINE = "seed:routine-pull"
    private const val LEGS_ROUTINE = "seed:routine-legs"

    data class SeedRoutine(
        val routine: RoutineEntity,
        val exercises: List<RoutineExerciseEntity>
    )

    private fun routineExercise(
        routineId: String,
        exerciseId: String,
        position: Int,
        workingSets: Int,
        repMin: Int,
        repMax: Int,
        restSeconds: Int,
        incrementKg: Double = 2.5
    ) = RoutineExerciseEntity(
        id = "$routineId:ex:$position",
        routineId = routineId,
        exerciseId = exerciseId,
        position = position,
        workingSets = workingSets,
        repMin = repMin,
        repMax = repMax,
        restSeconds = restSeconds,
        incrementKg = incrementKg
    )

    /** Editable example routines the user can try immediately. */
    val exampleRoutines: List<SeedRoutine> = listOf(
        SeedRoutine(
            routine = RoutineEntity(
                id = PUSH_ROUTINE,
                name = "Push (example)",
                position = 0,
                notes = "Chest, shoulders and triceps. Edit anything you like."
            ),
            exercises = listOf(
                routineExercise(PUSH_ROUTINE, "builtin:bench-press", 0, 3, 8, 12, 150),
                routineExercise(PUSH_ROUTINE, "builtin:overhead-press", 1, 3, 8, 12, 120),
                routineExercise(PUSH_ROUTINE, "builtin:incline-db-press", 2, 3, 10, 12, 90),
                routineExercise(PUSH_ROUTINE, "builtin:lateral-raise", 3, 3, 12, 15, 60),
                routineExercise(PUSH_ROUTINE, "builtin:triceps-pushdown", 4, 3, 10, 15, 60)
            )
        ),
        SeedRoutine(
            routine = RoutineEntity(
                id = PULL_ROUTINE,
                name = "Pull (example)",
                position = 1,
                notes = "Back and biceps."
            ),
            exercises = listOf(
                routineExercise(PULL_ROUTINE, "builtin:pull-up", 0, 3, 6, 10, 150),
                routineExercise(PULL_ROUTINE, "builtin:barbell-row", 1, 3, 8, 12, 120),
                routineExercise(PULL_ROUTINE, "builtin:lat-pulldown", 2, 3, 10, 12, 90),
                routineExercise(PULL_ROUTINE, "builtin:rear-delt-fly", 3, 3, 12, 15, 60),
                routineExercise(PULL_ROUTINE, "builtin:barbell-curl", 4, 3, 10, 12, 60)
            )
        ),
        SeedRoutine(
            routine = RoutineEntity(
                id = LEGS_ROUTINE,
                name = "Legs (example)",
                position = 2,
                notes = "Quads, hamstrings, glutes and calves."
            ),
            exercises = listOf(
                routineExercise(LEGS_ROUTINE, "builtin:back-squat", 0, 3, 6, 10, 180),
                routineExercise(LEGS_ROUTINE, "builtin:romanian-deadlift", 1, 3, 8, 12, 150),
                routineExercise(LEGS_ROUTINE, "builtin:leg-press", 2, 3, 10, 12, 120),
                routineExercise(LEGS_ROUTINE, "builtin:leg-curl", 3, 3, 10, 15, 90),
                routineExercise(LEGS_ROUTINE, "builtin:standing-calf-raise", 4, 4, 12, 15, 60)
            )
        )
    )

    fun newId(): String = UUID.randomUUID().toString()
}
