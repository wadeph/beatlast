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
        completed: Boolean = true
    ) = ExerciseSessionSnapshot(
        sessionId = sessionId,
        sessionStartedAt = startedAt,
        exerciseId = exerciseId,
        exerciseName = "Name $exerciseId",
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
    fun legacySessionWithSeveralExercisesProducesUniqueRowIds() {
        // Version 1.0.6 stored a whole routine inside one session: several exercises share
        // one session id. The Progress list must still give every row a unique key.
        val snapshots = listOf(
            snapshot("session-1", "builtin:bench-press", MuscleGroup.CHEST, 10, 1_000L),
            snapshot("session-1", "builtin:overhead-press", MuscleGroup.SHOULDERS, 8, 1_000L),
            snapshot("session-1", "builtin:bench-press", MuscleGroup.CHEST, 6, 1_000L)
        )

        val entries = buildFinishedEntries(snapshots)

        assertEquals(3, entries.size)
        assertEquals("Every row needs its own id", 3, entries.map { it.entryId }.distinct().size)
        assertTrue(entries.all { it.sessionId == "session-1" })
    }

    @Test
    fun newestFinishedExerciseComesFirst() {
        val entries = buildFinishedEntries(
            listOf(
                snapshot("old", "builtin:bench-press", MuscleGroup.CHEST, 10, 1_000L),
                snapshot("new", "builtin:overhead-press", MuscleGroup.SHOULDERS, 8, 2_000L)
            )
        )

        assertEquals("new", entries.first().sessionId)
        assertEquals("old", entries.last().sessionId)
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
    }
}
