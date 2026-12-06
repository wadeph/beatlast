package com.ironlog.app.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

/** One working set inside the per-exercise history, with comparison flags. */
data class HistorySet(
    val position: Int,
    val weightKg: Double,
    val reps: Int,
    val rir: Int?,
    val moreRepsAtSameWeight: Boolean,
    val moreWeightAtSameReps: Boolean
)

data class HistoryEntry(
    val sessionId: String,
    val startedAt: Long,
    val sets: List<HistorySet>
) {
    val hasImprovement: Boolean
        get() = sets.any { it.moreRepsAtSameWeight || it.moreWeightAtSameReps }
}

data class MuscleVolume(
    val muscle: MuscleGroup,
    val workingSets: Int,
    val exercises: List<ExerciseContribution>
)

data class ExerciseContribution(
    val exerciseId: String,
    val exerciseName: String,
    val workingSets: Int
)

data class WeeklyVolume(
    val weekStart: LocalDate,
    val muscles: List<MuscleVolume>
) {
    val totalWorkingSets: Int get() = muscles.sumOf { it.workingSets }
}

object Progress {

    private const val WEIGHT_EPSILON = 0.01

    /**
     * Per-exercise history ordered newest first. Each set is compared with the set at the
     * same position in the previous (older) session for that exercise.
     */
    fun buildHistory(sessions: List<ExerciseSessionSnapshot>): List<HistoryEntry> {
        val ordered = sessions.sortedByDescending { it.sessionStartedAt }
        return ordered.mapIndexed { index, snapshot ->
            val older = ordered.getOrNull(index + 1)
            val olderWorking = older?.workingSets.orEmpty()
            val sets = snapshot.workingSets.map { set ->
                val previous = olderWorking.getOrNull(set.position)
                val sameWeight = previous != null &&
                    abs(previous.weightKg - set.weightKg) <= WEIGHT_EPSILON
                val sameReps = previous != null && previous.reps == set.reps
                HistorySet(
                    position = set.position,
                    weightKg = set.weightKg,
                    reps = set.reps,
                    rir = set.rir,
                    moreRepsAtSameWeight = sameWeight && set.reps > previous!!.reps,
                    moreWeightAtSameReps = sameReps && set.weightKg > previous!!.weightKg + WEIGHT_EPSILON
                )
            }
            HistoryEntry(snapshot.sessionId, snapshot.sessionStartedAt, sets)
        }
    }

    /** Monday-based start of the week containing [epochMillis]. */
    fun weekStart(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /**
     * Working sets per primary muscle group for the week containing [referenceEpochMillis].
     * Warm-up sets, incomplete sets and skipped exercises never count.
     */
    fun weeklyVolume(
        sessions: List<ExerciseSessionSnapshot>,
        referenceEpochMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): WeeklyVolume {
        val start = weekStart(referenceEpochMillis, zone)
        val endExclusive = start.plusWeeks(1)
        val inWeek = sessions.filter { snapshot ->
            val date = Instant.ofEpochMilli(snapshot.sessionStartedAt).atZone(zone).toLocalDate()
            !snapshot.skipped && !date.isBefore(start) && date.isBefore(endExclusive)
        }

        val grouped = inWeek.groupBy { it.muscle }
        val muscles = grouped.map { (muscle, snapshots) ->
            val contributions = snapshots
                .groupBy { it.exerciseId }
                .map { (exerciseId, list) ->
                    ExerciseContribution(
                        exerciseId = exerciseId,
                        exerciseName = list.first().exerciseName,
                        workingSets = list.sumOf { it.workingSets.size }
                    )
                }
                .filter { it.workingSets > 0 }
                .sortedByDescending { it.workingSets }
            MuscleVolume(
                muscle = muscle,
                workingSets = contributions.sumOf { it.workingSets },
                exercises = contributions
            )
        }.sortedByDescending { it.workingSets }

        return WeeklyVolume(start, muscles)
    }
}
