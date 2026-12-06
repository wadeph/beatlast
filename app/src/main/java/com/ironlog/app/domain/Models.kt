package com.ironlog.app.domain

enum class MuscleGroup(val label: String) {
    CHEST("Chest"),
    BACK("Back"),
    SHOULDERS("Shoulders"),
    BICEPS("Biceps"),
    TRICEPS("Triceps"),
    FOREARMS("Forearms"),
    QUADS("Quads"),
    HAMSTRINGS("Hamstrings"),
    GLUTES("Glutes"),
    CALVES("Calves"),
    CORE("Core"),
    FULL_BODY("Full body");

    companion object {
        fun fromName(value: String?): MuscleGroup =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: FULL_BODY
    }
}

enum class SetType {
    WARMUP,
    WORKING;

    companion object {
        fun fromName(value: String?): SetType =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: WORKING
    }
}

/** One logged set, detached from storage. */
data class SetSnapshot(
    val id: String,
    val position: Int,
    val type: SetType,
    val weightKg: Double,
    val reps: Int,
    val rir: Int?,
    val completed: Boolean
)

/** One exercise as it appeared inside one finished session. */
data class ExerciseSessionSnapshot(
    val sessionId: String,
    val sessionStartedAt: Long,
    val exerciseId: String,
    val exerciseName: String,
    val muscle: MuscleGroup,
    val skipped: Boolean,
    val sets: List<SetSnapshot>
) {
    val workingSets: List<SetSnapshot>
        get() = sets.filter { it.type == SetType.WORKING && it.completed }
}

/** Result of the previous session for one exercise, aligned to today's rows. */
data class PreviousResults(
    val sessionId: String,
    val sessionStartedAt: Long,
    val warmups: List<SetSnapshot>,
    val working: List<SetSnapshot>
) {
    fun forRow(type: SetType, indexWithinType: Int): SetSnapshot? = when (type) {
        SetType.WARMUP -> warmups.getOrNull(indexWithinType)
        SetType.WORKING -> working.getOrNull(indexWithinType)
    }
}
