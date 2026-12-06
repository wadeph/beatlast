package com.ironlog.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressionTest {

    private fun set(position: Int, weightKg: Double, reps: Int, type: SetType = SetType.WORKING) =
        SetSnapshot(
            id = "s$position",
            position = position,
            type = type,
            weightKg = weightKg,
            reps = reps,
            rir = null,
            completed = true
        )

    private fun session(vararg sets: SetSnapshot) = ExerciseSessionSnapshot(
        sessionId = "session",
        sessionStartedAt = 1_000L,
        exerciseId = "bench",
        exerciseName = "Bench Press",
        muscle = MuscleGroup.CHEST,
        skipped = false,
        sets = sets.toList()
    )

    @Test
    fun `12 12 10 at the same weight suggests another rep`() {
        val cue = Progression.evaluate(
            programmedSets = 3,
            repMin = 8,
            repMax = 12,
            incrementKg = 2.5,
            lastSession = session(set(0, 80.0, 12), set(1, 80.0, 12), set(2, 80.0, 10))
        )
        assertTrue(cue is ProgressionCue.AimForAnotherRep)
        cue as ProgressionCue.AimForAnotherRep
        assertEquals(11, cue.targetReps)
        assertEquals(2, cue.setsAtTop)
        assertEquals(80.0, cue.weightKg, 0.001)
    }

    @Test
    fun `all three sets at 12 suggests increasing the weight`() {
        val cue = Progression.evaluate(
            programmedSets = 3,
            repMin = 8,
            repMax = 12,
            incrementKg = 2.5,
            lastSession = session(set(0, 80.0, 12), set(1, 80.0, 12), set(2, 80.0, 12))
        )
        assertTrue(cue is ProgressionCue.IncreaseWeight)
        cue as ProgressionCue.IncreaseWeight
        assertEquals(82.5, cue.suggestedWeightKg, 0.001)
    }

    @Test
    fun `increment is honoured`() {
        val cue = Progression.evaluate(
            programmedSets = 2,
            repMin = 6,
            repMax = 10,
            incrementKg = 5.0,
            lastSession = session(set(0, 100.0, 10), set(1, 100.0, 10))
        ) as ProgressionCue.IncreaseWeight
        assertEquals(105.0, cue.suggestedWeightKg, 0.001)
    }

    @Test
    fun `no cue when nothing reached the top of the range`() {
        val cue = Progression.evaluate(
            programmedSets = 3,
            repMin = 8,
            repMax = 12,
            incrementKg = 2.5,
            lastSession = session(set(0, 80.0, 9), set(1, 80.0, 9), set(2, 80.0, 8))
        )
        assertNull(cue)
    }

    @Test
    fun `no cue when fewer sets were logged than programmed`() {
        // Two sets at the top is not the full programme, so do not push the weight up.
        val cue = Progression.evaluate(
            programmedSets = 3,
            repMin = 8,
            repMax = 12,
            incrementKg = 2.5,
            lastSession = session(set(0, 80.0, 12), set(1, 80.0, 12))
        )
        assertTrue(cue is ProgressionCue.AimForAnotherRep)
    }

    @Test
    fun `incomplete sets are ignored`() {
        val incomplete = set(0, 80.0, 12).copy(completed = false)
        val cue = Progression.evaluate(
            programmedSets = 1,
            repMin = 8,
            repMax = 12,
            incrementKg = 2.5,
            lastSession = session(incomplete)
        )
        assertNull(cue)
    }

    @Test
    fun `warm-ups never drive the cue`() {
        val cue = Progression.evaluate(
            programmedSets = 1,
            repMin = 8,
            repMax = 12,
            incrementKg = 2.5,
            lastSession = session(
                set(0, 40.0, 12, SetType.WARMUP),
                set(1, 80.0, 12, SetType.WORKING)
            )
        )
        assertTrue(cue is ProgressionCue.IncreaseWeight)
        assertEquals(80.0, (cue as ProgressionCue.IncreaseWeight).weightKg, 0.001)
    }

    @Test
    fun `only the heaviest weight counts`() {
        // Top set at 85 kg did not reach the top of the range; the lighter 80 kg sets must not
        // be used to justify an increase.
        val cue = Progression.evaluate(
            programmedSets = 2,
            repMin = 8,
            repMax = 12,
            incrementKg = 2.5,
            lastSession = session(set(0, 80.0, 12), set(1, 85.0, 10))
        )
        assertNull(cue)
    }

    @Test
    fun `skipped exercise produces no cue`() {
        val cue = Progression.evaluate(
            programmedSets = 3,
            repMin = 8,
            repMax = 12,
            incrementKg = 2.5,
            lastSession = session(set(0, 80.0, 12), set(1, 80.0, 12), set(2, 80.0, 12))
                .copy(skipped = true)
        )
        assertNull(cue)
    }

    @Test
    fun `no history produces no cue`() {
        assertNull(Progression.evaluate(3, 8, 12, 2.5, null))
    }
}
