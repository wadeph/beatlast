package com.ironlog.app.ui.progress

import com.ironlog.app.domain.ExerciseSessionSnapshot
import com.ironlog.app.domain.MuscleGroup
import com.ironlog.app.domain.SetSnapshot
import com.ironlog.app.domain.SetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinishedExerciseEntriesTest {

    private fun snapshot(
        sessionId: String,
        exerciseId: String,
        muscle: MuscleGroup,
        reps: Int,
        startedAt: Long,
        skipped: Boolean = false,
        completed: Boolean = true,
        name: String = "Name $exerciseId"
    ) = ExerciseSessionSnapshot(
        sessionId = sessionId,
        sessionStartedAt = startedAt,
        exerciseId = exerciseId,
        exerciseName = name,
        muscle = muscle,
        skipped = skipped,
        sets = listOf(
            SetSnapshot(
                id = "$sessionId:$exerciseId:set",
                position = 0,
                type = SetType.WORKING,
                weightKg = 80.0,
                reps = reps,
                rir = null,
                completed = completed
            )
        )
    )

    @Test
    fun repeatedSessionsOfSameActivityProduceOneBarWithoutDuplicates() {
        val snapshots = listOf(
            snapshot("s1", "builtin:bench-press", MuscleGroup.CHEST, 8, 1_000L),
            snapshot("s2", "builtin:bench-press", MuscleGroup.CHEST, 9, 2_000L),
            snapshot("s3", "builtin:bench-press", MuscleGroup.CHEST, 10, 3_000L),
            snapshot("s4", "builtin:bench-press", MuscleGroup.CHEST, 12, 4_000L)
        )

        val entries = buildFinishedEntries(snapshots)

        assertEquals("Only one bar per activity", 1, entries.size)
        assertEquals(1, entries.map { it.exerciseId }.distinct().size)
        assertEquals("Only one bench bar rendered", 1, entries.map { it.entryId }.distinct().size)
        assertEquals(4, entries.single().sessionCount)
    }

    @Test
    fun activityBarShowsLatestEntryPreviewWhileKeepingAllEntriesCount() {
        val snapshots = listOf(
            snapshot("old", "builtin:bench-press", MuscleGroup.CHEST, 8, 1_000L, name = "Barbell Bench Press"),
            snapshot("new", "builtin:bench-press", MuscleGroup.CHEST, 11, 5_000L, name = "Barbell Bench Press"),
            snapshot("mid", "builtin:bench-press", MuscleGroup.CHEST, 10, 3_000L, name = "Barbell Bench Press")
        )

        val bar = buildFinishedEntries(snapshots).single()

        assertEquals(3, bar.sessionCount)
        assertEquals(5_000L, bar.startedAt)
        assertEquals("new", bar.sessionId)
        assertEquals(listOf(11), bar.workingSets.map { it.reps })
    }

    @Test
    fun distinctActivitiesHaveUniqueIdsAndNewestActivityComesFirst() {
        val snapshots = listOf(
            snapshot("bench-old", "builtin:bench-press", MuscleGroup.CHEST, 10, 1_000L),
            snapshot("ohp-new", "builtin:overhead-press", MuscleGroup.SHOULDERS, 8, 2_000L),
            snapshot("bench-mid", "builtin:bench-press", MuscleGroup.CHEST, 9, 1_500L),
            // Legacy multi-exercise session: two exercises share sessionId
            snapshot("legacy", "builtin:bench-press", MuscleGroup.CHEST, 7, 1_500L),
            snapshot("legacy", "builtin:overhead-press", MuscleGroup.SHOULDERS, 6, 1_500L)
        )

        val entries = buildFinishedEntries(snapshots)

        assertEquals(2, entries.size)
        assertEquals(2, entries.map { it.entryId }.distinct().size)
        assertEquals(2, entries.map { it.exerciseId }.distinct().size)
        assertEquals("builtin:overhead-press", entries.first().exerciseId)
        assertEquals("builtin:bench-press", entries.last().exerciseId)
        assertEquals(3, entries.last().sessionCount)
        assertEquals(2, entries.first().sessionCount)
    }

    @Test
    fun skippedAndEmptyExercisesAreHidden() {
        val entries = buildFinishedEntries(
            listOf(
                snapshot("s1", "builtin:bench-press", MuscleGroup.CHEST, 10, 1_000L, skipped = true),
                snapshot("s2", "builtin:bench-press", MuscleGroup.CHEST, 10, 2_000L, completed = false),
                snapshot("s3", "builtin:bench-press", MuscleGroup.CHEST, 10, 3_000L)
            )
        )

        assertEquals(1, entries.size)
        assertEquals("s3", entries.single().sessionId)
        assertTrue(entries.single().sessionCount == 1)
    }
}
