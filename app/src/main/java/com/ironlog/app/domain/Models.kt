package com.ironlog.app.domain

import java.time.Instant
import java.time.ZoneId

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

/**
 * Lifetime training totals for the profile page.
 *
 * Derived entirely from finished sessions, so it never needs its own storage. Working-set
 * counts follow the same rule as the Progress tab: warm-ups, incomplete sets and skipped
 * exercises do not count.
 */
data class ProfileSummary(
    val finishedWorkouts: Int,
    val trainingDays: Int,
    val workingSets: Int,
    val exercisesTrained: Int,
    val totalVolumeKg: Double,
    val lastWorkoutAt: Long?,
    val firstWorkoutAt: Long?,
    val topMuscle: MuscleGroup?
) {
    val hasTraining: Boolean get() = finishedWorkouts > 0

    companion object {
        val EMPTY = ProfileSummary(
            finishedWorkouts = 0,
            trainingDays = 0,
            workingSets = 0,
            exercisesTrained = 0,
            totalVolumeKg = 0.0,
            lastWorkoutAt = null,
            firstWorkoutAt = null,
            topMuscle = null
        )

        /**
         * Builds the summary from finished-session snapshots.
         *
         * [distinctSessionIds] must be the ids of finished sessions only, because a snapshot
         * list can hold several exercises from the same workout.
         */
        fun from(
            snapshots: List<ExerciseSessionSnapshot>,
            distinctSessionIds: Set<String>,
            zone: ZoneId = ZoneId.systemDefault()
        ): ProfileSummary {
            val counted = snapshots.filter { !it.skipped }
            val working = counted.flatMap { it.workingSets }

            val days = distinctSessionIds.mapNotNull { id ->
                snapshots.firstOrNull { it.sessionId == id }?.sessionStartedAt
            }.map { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }.distinct()

            val byMuscle = counted
                .groupBy { it.muscle }
                .mapValues { (_, list) -> list.sumOf { it.workingSets.size } }
                .filterValues { it > 0 }
            val topMuscle = byMuscle.maxByOrNull { it.value }?.key

            val timestamps = distinctSessionIds.mapNotNull { id ->
                snapshots.firstOrNull { it.sessionId == id }?.sessionStartedAt
            }

            return ProfileSummary(
                finishedWorkouts = distinctSessionIds.size,
                trainingDays = days.size,
                workingSets = working.size,
                exercisesTrained = counted.filter { it.workingSets.isNotEmpty() }
                    .map { it.exerciseId }.distinct().size,
                // Bodyweight sets carry 0 kg, so they add reps but no tonnage.
                totalVolumeKg = working.sumOf { it.weightKg * it.reps },
                lastWorkoutAt = timestamps.maxOrNull(),
                firstWorkoutAt = timestamps.minOrNull(),
                topMuscle = topMuscle
            )
        }
    }
}
