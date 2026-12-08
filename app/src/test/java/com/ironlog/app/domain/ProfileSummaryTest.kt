package com.ironlog.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ProfileSummaryTest {

    private val zone: ZoneId = ZoneId.of("UTC")

    private fun millis(date: LocalDate): Long =
        date.atStartOfDay(zone).toInstant().toEpochMilli()

    private fun set(
        position: Int,
        weightKg: Double,
        reps: Int,
        type: SetType = SetType.WORKING,
        completed: Boolean = true
    ) = SetSnapshot("s$position", position, type, weightKg, reps, null, completed)

    private fun snapshot(
        sessionId: String,
        date: LocalDate,
        exerciseId: String = "bench",
        name: String = "Bench Press",
        muscle: MuscleGroup = MuscleGroup.CHEST,
        skipped: Boolean = false,
        sets: List<SetSnapshot>
    ) = ExerciseSessionSnapshot(
        sessionId = sessionId,
        sessionStartedAt = millis(date),
        exerciseId = exerciseId,
        exerciseName = name,
        muscle = muscle,
        skipped = skipped,
        sets = sets
    )

    @Test
    fun emptyHistoryProducesAnEmptySummary() {
        val summary = ProfileSummary.from(emptyList(), emptySet(), zone)
        assertEquals(0, summary.finishedWorkouts)
        assertEquals(0, summary.workingSets)
        assertEquals(0, summary.trainingDays)
        assertNull(summary.topMuscle)
        assertNull(summary.lastWorkoutAt)
        assertFalse(summary.hasTraining)
    }

    @Test
    fun warmupsAndIncompleteSetsDoNotCount() {
        val summary = ProfileSummary.from(
            snapshots = listOf(
                snapshot(
                    sessionId = "a",
                    date = LocalDate.of(2026, 1, 5),
                    sets = listOf(
                        set(0, 40.0, 12, SetType.WARMUP),
                        set(1, 80.0, 10),
                        set(2, 80.0, 9),
                        set(3, 80.0, 8, completed = false)
                    )
                )
            ),
            distinctSessionIds = setOf("a"),
            zone = zone
        )

        assertEquals("Only completed working sets count", 2, summary.workingSets)
        assertEquals(1, summary.finishedWorkouts)
    }

    @Test
    fun skippedExercisesContributeNothing() {
        val summary = ProfileSummary.from(
            snapshots = listOf(
                snapshot(
                    sessionId = "a",
                    date = LocalDate.of(2026, 1, 5),
                    exerciseId = "squat",
                    muscle = MuscleGroup.QUADS,
                    skipped = true,
                    sets = listOf(set(0, 100.0, 5))
                ),
                snapshot(
                    sessionId = "a",
                    date = LocalDate.of(2026, 1, 5),
                    sets = listOf(set(0, 80.0, 10))
                )
            ),
            distinctSessionIds = setOf("a"),
            zone = zone
        )

        assertEquals(1, summary.workingSets)
        assertEquals(1, summary.exercisesTrained)
        assertEquals(MuscleGroup.CHEST, summary.topMuscle)
    }

    @Test
    fun severalExercisesInOneWorkoutCountAsOneWorkoutAndOneDay() {
        val day = LocalDate.of(2026, 1, 5)
        val summary = ProfileSummary.from(
            snapshots = listOf(
                snapshot("a", day, "bench", muscle = MuscleGroup.CHEST, sets = listOf(set(0, 80.0, 10))),
                snapshot("a", day, "row", "Row", MuscleGroup.BACK, sets = listOf(set(0, 60.0, 10))),
                snapshot("a", day, "curl", "Curl", MuscleGroup.BICEPS, sets = listOf(set(0, 15.0, 12)))
            ),
            distinctSessionIds = setOf("a"),
            zone = zone
        )

        assertEquals(1, summary.finishedWorkouts)
        assertEquals(1, summary.trainingDays)
        assertEquals(3, summary.workingSets)
        assertEquals(3, summary.exercisesTrained)
    }

    @Test
    fun twoWorkoutsOnTheSameDayCountAsTwoWorkoutsButOneDay() {
        val day = LocalDate.of(2026, 1, 5)
        val summary = ProfileSummary.from(
            snapshots = listOf(
                snapshot("a", day, sets = listOf(set(0, 80.0, 10))),
                snapshot("b", day, "squat", "Squat", MuscleGroup.QUADS, sets = listOf(set(0, 100.0, 5)))
            ),
            distinctSessionIds = setOf("a", "b"),
            zone = zone
        )

        assertEquals(2, summary.finishedWorkouts)
        assertEquals(1, summary.trainingDays)
    }

    @Test
    fun volumeIsWeightTimesRepsForWorkingSetsOnly() {
        val summary = ProfileSummary.from(
            snapshots = listOf(
                snapshot(
                    sessionId = "a",
                    date = LocalDate.of(2026, 1, 5),
                    sets = listOf(
                        set(0, 40.0, 12, SetType.WARMUP),
                        set(1, 80.0, 10),
                        set(2, 80.0, 9)
                    )
                )
            ),
            distinctSessionIds = setOf("a"),
            zone = zone
        )

        assertEquals(80.0 * 10 + 80.0 * 9, summary.totalVolumeKg, 0.001)
    }

    @Test
    fun bodyweightSetsAddRepsButNoTonnage() {
        val summary = ProfileSummary.from(
            snapshots = listOf(
                snapshot(
                    sessionId = "a",
                    date = LocalDate.of(2026, 1, 5),
                    exerciseId = "pullup",
                    name = "Pull-up",
                    muscle = MuscleGroup.BACK,
                    sets = listOf(set(0, 0.0, 12), set(1, 0.0, 10))
                )
            ),
            distinctSessionIds = setOf("a"),
            zone = zone
        )

        assertEquals(2, summary.workingSets)
        assertEquals(0.0, summary.totalVolumeKg, 0.001)
    }

    @Test
    fun topMuscleIsTheOneWithTheMostWorkingSets() {
        val day = LocalDate.of(2026, 1, 5)
        val summary = ProfileSummary.from(
            snapshots = listOf(
                snapshot("a", day, "bench", muscle = MuscleGroup.CHEST, sets = listOf(set(0, 80.0, 10))),
                snapshot("a", day, "squat", "Squat", MuscleGroup.QUADS, sets = listOf(set(0, 100.0, 5), set(1, 100.0, 5))),
                snapshot("a", day, "curl", "Curl", MuscleGroup.BICEPS, sets = listOf(set(0, 15.0, 12)))
            ),
            distinctSessionIds = setOf("a"),
            zone = zone
        )

        assertEquals(MuscleGroup.QUADS, summary.topMuscle)
    }

    @Test
    fun firstAndLastWorkoutSpanTheRecordedHistory() {
        val summary = ProfileSummary.from(
            snapshots = listOf(
                snapshot("b", LocalDate.of(2026, 2, 10), sets = listOf(set(0, 80.0, 10))),
                snapshot("a", LocalDate.of(2026, 1, 5), sets = listOf(set(0, 80.0, 10)))
            ),
            distinctSessionIds = setOf("a", "b"),
            zone = zone
        )

        assertEquals(millis(LocalDate.of(2026, 1, 5)), summary.firstWorkoutAt)
        assertEquals(millis(LocalDate.of(2026, 2, 10)), summary.lastWorkoutAt)
        assertTrue(summary.hasTraining)
    }

    @Test
    fun anExerciseWithOnlyWarmupsIsNotCountedAsTrained() {
        val summary = ProfileSummary.from(
            snapshots = listOf(
                snapshot(
                    sessionId = "a",
                    date = LocalDate.of(2026, 1, 5),
                    sets = listOf(set(0, 40.0, 12, SetType.WARMUP))
                )
            ),
            distinctSessionIds = setOf("a"),
            zone = zone
        )

        assertEquals(0, summary.workingSets)
        assertEquals(0, summary.exercisesTrained)
    }
}
