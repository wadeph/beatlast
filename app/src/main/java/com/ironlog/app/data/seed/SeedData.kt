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

    /**
     * Broad built-in library. Every exercise stands on its own; the Train tab groups the
     * Chest, Shoulders, Back and Arm entries into dropdown menus.
     */
    val builtinExercises: List<ExerciseEntity> = listOf(
        // ------------------------------------------------------------------ Chest
        exercise("bench-press", "Barbell Bench Press", MuscleGroup.CHEST),
        exercise("incline-barbell-press", "Incline Barbell Press", MuscleGroup.CHEST),
        exercise("decline-bench-press", "Decline Bench Press", MuscleGroup.CHEST),
        exercise("dumbbell-bench-press", "Dumbbell Bench Press", MuscleGroup.CHEST),
        exercise("incline-db-press", "Incline Dumbbell Press", MuscleGroup.CHEST),
        exercise("decline-dumbbell-press", "Decline Dumbbell Press", MuscleGroup.CHEST),
        exercise("dumbbell-fly", "Dumbbell Fly", MuscleGroup.CHEST),
        exercise("cable-fly", "Cable Fly", MuscleGroup.CHEST),
        exercise("cable-crossover", "Cable Crossover", MuscleGroup.CHEST),
        exercise("pec-deck", "Pec Deck Fly", MuscleGroup.CHEST),
        exercise("machine-chest-press", "Machine Chest Press", MuscleGroup.CHEST),
        exercise("chest-dip", "Chest Dip", MuscleGroup.CHEST, bodyweight = true),
        exercise("push-up", "Push-Up", MuscleGroup.CHEST, bodyweight = true),

        // ------------------------------------------------------------------ Shoulders
        exercise("overhead-press", "Overhead Press", MuscleGroup.SHOULDERS),
        exercise("seated-dumbbell-press", "Seated Dumbbell Press", MuscleGroup.SHOULDERS),
        exercise("arnold-press", "Arnold Press", MuscleGroup.SHOULDERS),
        exercise("push-press", "Push Press", MuscleGroup.SHOULDERS),
        exercise("machine-shoulder-press", "Machine Shoulder Press", MuscleGroup.SHOULDERS),
        exercise("lateral-raise", "Lateral Raise", MuscleGroup.SHOULDERS),
        exercise("cable-lateral-raise", "Cable Lateral Raise", MuscleGroup.SHOULDERS),
        exercise("front-raise", "Front Raise", MuscleGroup.SHOULDERS),
        exercise("rear-delt-fly", "Rear Delt Fly", MuscleGroup.SHOULDERS),
        exercise("face-pull", "Face Pull", MuscleGroup.SHOULDERS),
        exercise("upright-row", "Upright Row", MuscleGroup.SHOULDERS),
        exercise("barbell-shrug", "Barbell Shrug", MuscleGroup.SHOULDERS),
        exercise("dumbbell-shrug", "Dumbbell Shrug", MuscleGroup.SHOULDERS),

        // ------------------------------------------------------------------ Back
        exercise("pull-up", "Pull-Up", MuscleGroup.BACK, bodyweight = true),
        exercise("chin-up", "Chin-Up", MuscleGroup.BACK, bodyweight = true),
        exercise("lat-pulldown", "Lat Pulldown", MuscleGroup.BACK),
        exercise("close-grip-pulldown", "Close-Grip Lat Pulldown", MuscleGroup.BACK),
        exercise("barbell-row", "Barbell Row", MuscleGroup.BACK),
        exercise("pendlay-row", "Pendlay Row", MuscleGroup.BACK),
        exercise("dumbbell-row", "One-Arm Dumbbell Row", MuscleGroup.BACK),
        exercise("t-bar-row", "T-Bar Row", MuscleGroup.BACK),
        exercise("chest-supported-row", "Chest-Supported Row", MuscleGroup.BACK),
        exercise("seated-cable-row", "Seated Cable Row", MuscleGroup.BACK),
        exercise("machine-row", "Machine Row", MuscleGroup.BACK),
        exercise("straight-arm-pulldown", "Straight-Arm Pulldown", MuscleGroup.BACK),
        exercise("rack-pull", "Rack Pull", MuscleGroup.BACK),
        exercise("inverted-row", "Inverted Row", MuscleGroup.BACK, bodyweight = true),
        exercise("back-extension", "Back Extension", MuscleGroup.BACK, bodyweight = true),

        // ------------------------------------------------------------------ Arm
        // Arm collects biceps, triceps and forearms; each exercise keeps its real muscle
        // group so weekly volume and progress stay accurate.
        exercise("barbell-curl", "Barbell Curl", MuscleGroup.BICEPS),
        exercise("dumbbell-curl", "Dumbbell Curl", MuscleGroup.BICEPS),
        exercise("ez-bar-curl", "EZ-Bar Curl", MuscleGroup.BICEPS),
        exercise("hammer-curl", "Hammer Curl", MuscleGroup.BICEPS),
        exercise("preacher-curl", "Preacher Curl", MuscleGroup.BICEPS),
        exercise("concentration-curl", "Concentration Curl", MuscleGroup.BICEPS),
        exercise("cable-curl", "Cable Curl", MuscleGroup.BICEPS),
        exercise("incline-dumbbell-curl", "Incline Dumbbell Curl", MuscleGroup.BICEPS),
        exercise("spider-curl", "Spider Curl", MuscleGroup.BICEPS),
        exercise("triceps-pushdown", "Triceps Pushdown", MuscleGroup.TRICEPS),
        exercise("skullcrusher", "Skullcrusher", MuscleGroup.TRICEPS),
        exercise("dip", "Dip", MuscleGroup.TRICEPS, bodyweight = true),
        exercise("overhead-triceps-extension", "Overhead Triceps Extension", MuscleGroup.TRICEPS),
        exercise("cable-overhead-triceps-extension", "Cable Overhead Triceps Extension", MuscleGroup.TRICEPS),
        exercise("close-grip-bench-press", "Close-Grip Bench Press", MuscleGroup.TRICEPS),
        exercise("triceps-kickback", "Triceps Kickback", MuscleGroup.TRICEPS),
        exercise("single-arm-triceps-extension", "Single-Arm Triceps Extension", MuscleGroup.TRICEPS),
        exercise("bench-dip", "Bench Dip", MuscleGroup.TRICEPS, bodyweight = true),
        exercise("diamond-push-up", "Diamond Push-Up", MuscleGroup.TRICEPS, bodyweight = true),
        exercise("wrist-curl", "Wrist Curl", MuscleGroup.FOREARMS),
        exercise("reverse-wrist-curl", "Reverse Wrist Curl", MuscleGroup.FOREARMS),
        exercise("reverse-curl", "Reverse Curl", MuscleGroup.FOREARMS),
        exercise("farmers-carry", "Farmer's Carry", MuscleGroup.FOREARMS),
        exercise("wrist-roller", "Wrist Roller", MuscleGroup.FOREARMS),
        exercise("zottman-curl", "Zottman Curl", MuscleGroup.FOREARMS),
        exercise("plate-pinch", "Plate Pinch", MuscleGroup.FOREARMS),

        // ------------------------------------------------------------------ Other muscle groups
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
