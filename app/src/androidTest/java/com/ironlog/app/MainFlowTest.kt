package com.ironlog.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ironlog.app.domain.SetType
import com.ironlog.app.domain.Units
import com.ironlog.app.domain.WeightUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end checks against a real Room database on the device.
 *
 * Covers the main flow the user asked to verify: log a workout, reopen the app mid-session,
 * finish it, then start the routine again and see the previous results.
 */
@RunWith(AndroidJUnit4::class)
class MainFlowTest {

    private lateinit var device: TestDevice

    @Before
    fun setUp() = runBlocking {
        device = TestDevice("phone", "device-A")
        device.repository.seedIfNeeded()
    }

    @After
    fun tearDown() = device.close()

    @Test
    fun exampleRoutinesAreAvailableImmediately() = runBlocking {
        val routines = device.repository.observeRoutines().first()
        assertTrue(routines.any { it.name.contains("Push") })
        assertTrue(routines.any { it.name.contains("Pull") })
        assertTrue(routines.any { it.name.contains("Legs") })
    }

    @Test
    fun previousResultsAppearOnTheNextSession() = runBlocking {
        // First workout: 80 kg for 10, 9, 8.
        val first = device.repository.startSessionFromRoutine("seed:routine-push")
        val bench = device.repository.sessionExercises(first)
            .first { it.exerciseId == "builtin:bench-press" }
        val sets = device.repository.sessionSets(first).filter { it.sessionExerciseId == bench.id }
        val reps = listOf(10, 9, 8)
        sets.forEachIndexed { index, set ->
            device.repository.updateSetValues(set.id, 80.0, reps[index], null)
            device.repository.completeSet(set.id)
        }
        device.repository.finishSession(first)

        // Second workout: previous results must line up row by row.
        val second = device.repository.startSessionFromRoutine("seed:routine-push")
        val previous = device.repository.previousResults("builtin:bench-press", second)
        assertNotNull(previous)
        previous!!

        assertEquals(3, previous.working.size)
        assertEquals(listOf(10, 9, 8), previous.working.map { it.reps })
        assertTrue(previous.working.all { it.weightKg == 80.0 })

        // Row 1 shows 10, row 2 shows 9, row 3 shows 8.
        assertEquals(10, previous.forRow(SetType.WORKING, 0)!!.reps)
        assertEquals(9, previous.forRow(SetType.WORKING, 1)!!.reps)
        assertEquals(8, previous.forRow(SetType.WORKING, 2)!!.reps)
    }

    @Test
    fun copyingAPreviousResultFillsTodaysSet() = runBlocking {
        val first = device.repository.startSessionFromRoutine("seed:routine-push")
        val bench = device.repository.sessionExercises(first)
            .first { it.exerciseId == "builtin:bench-press" }
        val sets = device.repository.sessionSets(first).filter { it.sessionExerciseId == bench.id }
        sets.forEach { device.repository.updateSetValues(it.id, 80.0, 10, 2) }
        sets.forEach { device.repository.completeSet(it.id) }
        device.repository.finishSession(first)

        val second = device.repository.startSessionFromRoutine("seed:routine-push")
        val bench2 = device.repository.sessionExercises(second)
            .first { it.exerciseId == "builtin:bench-press" }
        val secondSets = device.repository.sessionSets(second).filter { it.sessionExerciseId == bench2.id }
        val previous = device.repository.previousResults("builtin:bench-press", second)!!

        device.repository.copyPreviousIntoSet(secondSets[0].id, previous.working[0])

        val updated = device.repository.sessionSets(second).first { it.id == secondSets[0].id }
        assertEquals(80.0, updated.weightKg, 0.001)
        assertEquals(10, updated.reps)
        assertEquals(2, updated.rir)
    }

    @Test
    fun reopeningMidSessionKeepsEveryLoggedSet() = runBlocking {
        val sessionId = device.repository.startSessionFromRoutine("seed:routine-push")
        val bench = device.repository.sessionExercises(sessionId)
            .first { it.exerciseId == "builtin:bench-press" }
        val sets = device.repository.sessionSets(sessionId).filter { it.sessionExerciseId == bench.id }

        device.repository.updateSetValues(sets[0].id, 80.0, 10, null)
        device.repository.completeSet(sets[0].id)
        device.repository.updateSetValues(sets[1].id, 80.0, 9, null)

        // Simulate the app being closed and reopened: a fresh read of the same database.
        val inProgress = device.repository.inProgressSession()
        assertNotNull(inProgress)
        assertEquals(sessionId, inProgress!!.id)
        assertNull(inProgress.finishedAt)

        val reloaded = device.repository.sessionSets(sessionId)
            .filter { it.sessionExerciseId == bench.id }
        assertTrue(reloaded.first { it.id == sets[0].id }.completed)
        assertEquals(80.0, reloaded.first { it.id == sets[0].id }.weightKg, 0.001)
        // The partially entered set is preserved too.
        assertEquals(9, reloaded.first { it.id == sets[1].id }.reps)
        assertFalse(reloaded.first { it.id == sets[1].id }.completed)
    }

    @Test
    fun restTimerSurvivesReopening() = runBlocking {
        val sessionId = device.repository.startSessionFromRoutine("seed:routine-push")
        val bench = device.repository.sessionExercises(sessionId)
            .first { it.exerciseId == "builtin:bench-press" }
        val set = device.repository.sessionSets(sessionId).first { it.sessionExerciseId == bench.id }

        device.repository.updateSetValues(set.id, 80.0, 10, null)
        val endsAt = device.repository.completeSet(set.id)
        assertNotNull("Completing a working set starts the rest timer", endsAt)

        // Reopen: the persisted end time is still there, so the remaining time is correct.
        val session = device.repository.inProgressSession()!!
        assertNotNull(session.restEndsAt)
        assertEquals(endsAt, session.restEndsAt)
        val remaining = session.restEndsAt!! - System.currentTimeMillis()
        assertTrue("Remaining time is positive and close to the programmed rest", remaining > 0)
        assertTrue(remaining <= bench.restSeconds * 1000L)
    }

    @Test
    fun addingThirtySecondsAndSkippingTheTimer() = runBlocking {
        val sessionId = device.repository.startSessionFromRoutine("seed:routine-push")
        val bench = device.repository.sessionExercises(sessionId)
            .first { it.exerciseId == "builtin:bench-press" }
        val set = device.repository.sessionSets(sessionId).first { it.sessionExerciseId == bench.id }
        device.repository.updateSetValues(set.id, 80.0, 10, null)
        val endsAt = device.repository.completeSet(set.id)!!

        device.repository.addRestSeconds(sessionId, 30)
        val extended = device.repository.inProgressSession()!!
        assertEquals(endsAt + 30_000L, extended.restEndsAt)

        device.repository.skipRest(sessionId)
        assertNull(device.repository.inProgressSession()!!.restEndsAt)
    }

    @Test
    fun warmUpSetsDoNotStartTheRestTimer() = runBlocking {
        val sessionId = device.repository.startSessionFromRoutine("seed:routine-push")
        val bench = device.repository.sessionExercises(sessionId)
            .first { it.exerciseId == "builtin:bench-press" }
        device.repository.addSet(bench.id, SetType.WARMUP)
        val warmup = device.repository.sessionSets(sessionId)
            .filter { it.sessionExerciseId == bench.id }
            .first { it.type == SetType.WARMUP.name }

        device.repository.updateSetValues(warmup.id, 40.0, 12, null)
        val endsAt = device.repository.completeSet(warmup.id)
        assertNull("Warm-ups must not start the rest timer", endsAt)
    }

    @Test
    fun undoRestoresAnAccidentallyCompletedSet() = runBlocking {
        val sessionId = device.repository.startSessionFromRoutine("seed:routine-push")
        val bench = device.repository.sessionExercises(sessionId)
            .first { it.exerciseId == "builtin:bench-press" }
        val set = device.repository.sessionSets(sessionId).first { it.sessionExerciseId == bench.id }

        device.repository.updateSetValues(set.id, 80.0, 10, null)
        device.repository.completeSet(set.id)
        assertTrue(device.repository.sessionSets(sessionId).first { it.id == set.id }.completed)

        device.repository.uncompleteSet(set.id)
        val restored = device.repository.sessionSets(sessionId).first { it.id == set.id }
        assertFalse(restored.completed)
        assertNull(restored.completedAt)
        // Undoing also clears the timer the completion started.
        assertNull(device.repository.inProgressSession()!!.restEndsAt)
    }

    @Test
    fun midWorkoutChangesStayInTheSessionUnlessTheRoutineIsUpdated() = runBlocking {
        val sessionId = device.repository.startSessionFromRoutine("seed:routine-push")
        val before = device.repository.observeRoutineDetail("seed:routine-push").first()!!.items.size

        device.repository.addExerciseToSession(sessionId, "builtin:dip")
        val sessionExercises = device.repository.sessionExercises(sessionId)
        assertTrue(sessionExercises.any { it.exerciseId == "builtin:dip" })

        // The routine is untouched until the user asks for it.
        val after = device.repository.observeRoutineDetail("seed:routine-push").first()!!.items.size
        assertEquals(before, after)

        device.repository.finishSession(sessionId)
        device.repository.updateRoutineFromSession(sessionId)
        val updated = device.repository.observeRoutineDetail("seed:routine-push").first()!!.items.size
        assertEquals(before + 1, updated)
    }

    @Test
    fun skippedExerciseIsExcludedFromHistory() = runBlocking {
        val sessionId = device.repository.startSessionFromRoutine("seed:routine-push")
        val exercises = device.repository.sessionExercises(sessionId)
        val bench = exercises.first { it.exerciseId == "builtin:bench-press" }
        val sets = device.repository.sessionSets(sessionId).filter { it.sessionExerciseId == bench.id }
        sets.forEach { device.repository.updateSetValues(it.id, 80.0, 10, null) }
        sets.forEach { device.repository.completeSet(it.id) }
        device.repository.setExerciseSkipped(bench.id, true)
        device.repository.finishSession(sessionId)

        val history = device.repository.exerciseHistory()
        assertFalse(history.any { it.exerciseId == "builtin:bench-press" && !it.skipped })
    }

    @Test
    fun unitSwitchPreservesRecordedWeights() = runBlocking {
        val sessionId = device.repository.startSessionFromRoutine("seed:routine-push")
        val bench = device.repository.sessionExercises(sessionId)
            .first { it.exerciseId == "builtin:bench-press" }
        val sets = device.repository.sessionSets(sessionId).filter { it.sessionExerciseId == bench.id }
        sets.forEach { device.repository.updateSetValues(it.id, 82.5, 10, null) }
        sets.forEach { device.repository.completeSet(it.id) }
        device.repository.finishSession(sessionId)

        device.repository.setUnit(WeightUnit.LB)
        val stored = device.repository.exerciseHistory()
            .first { it.exerciseId == "builtin:bench-press" }
            .workingSets
        assertEquals(82.5, stored.first().weightKg, 0.001)
        // Display converts without touching storage.
        assertEquals(181.88, Units.toDisplay(stored.first().weightKg, WeightUnit.LB), 0.01)
    }

    @Test
    fun warmUpsAreExcludedFromWeeklyVolume() = runBlocking {
        val sessionId = device.repository.startSessionFromRoutine("seed:routine-push")
        val bench = device.repository.sessionExercises(sessionId)
            .first { it.exerciseId == "builtin:bench-press" }
        device.repository.addSet(bench.id, SetType.WARMUP)

        val all = device.repository.sessionSets(sessionId).filter { it.sessionExerciseId == bench.id }
        all.forEach { set ->
            val isWarmup = set.type == SetType.WARMUP.name
            device.repository.updateSetValues(set.id, if (isWarmup) 40.0 else 80.0, 10, null)
            device.repository.completeSet(set.id)
        }
        device.repository.finishSession(sessionId)

        val history = device.repository.exerciseHistory()
        val volume = com.ironlog.app.domain.Progress.weeklyVolume(history, System.currentTimeMillis())
        val chest = volume.muscles.firstOrNull { it.muscle.name == "CHEST" }
        assertNotNull(chest)
        // Three working sets only; the warm-up is not counted.
        assertEquals(3, chest!!.workingSets)
    }

    @Test
    fun bodyweightExerciseRecordsZeroWeight() = runBlocking {
        val sessionId = device.repository.startEmptySession()
        device.repository.addExerciseToSession(sessionId, "builtin:push-up")
        val exercise = device.repository.sessionExercises(sessionId).first()
        assertTrue(exercise.isBodyweight)

        val set = device.repository.sessionSets(sessionId).first()
        device.repository.updateSetValues(set.id, 0.0, 15, null)
        device.repository.completeSet(set.id)
        device.repository.finishSession(sessionId)

        val logged = device.repository.exerciseHistory().first { it.exerciseId == "builtin:push-up" }
        assertEquals(0.0, logged.workingSets.first().weightKg, 0.001)
        assertEquals(15, logged.workingSets.first().reps)
    }

    @Test
    fun historyHighlightsProgressBetweenSessions() = runBlocking {
        // Session 1: 80 kg × 10
        val first = device.repository.startSessionFromRoutine("seed:routine-push")
        var bench = device.repository.sessionExercises(first).first { it.exerciseId == "builtin:bench-press" }
        var sets = device.repository.sessionSets(first).filter { it.sessionExerciseId == bench.id }
        sets.forEach { device.repository.updateSetValues(it.id, 80.0, 10, null) }
        sets.forEach { device.repository.completeSet(it.id) }
        device.repository.finishSession(first)

        // Session 2: 80 kg × 12 (more reps at the same weight)
        val second = device.repository.startSessionFromRoutine("seed:routine-push")
        bench = device.repository.sessionExercises(second).first { it.exerciseId == "builtin:bench-press" }
        sets = device.repository.sessionSets(second).filter { it.sessionExerciseId == bench.id }
        sets.forEach { device.repository.updateSetValues(it.id, 80.0, 12, null) }
        sets.forEach { device.repository.completeSet(it.id) }
        device.repository.finishSession(second)

        val history = com.ironlog.app.domain.Progress.buildHistory(
            device.repository.historyForExercise("builtin:bench-press")
        )
        val latest = history.first()
        assertTrue(latest.sets.all { it.moreRepsAtSameWeight })
    }

    @Test
    fun progressionCueAppearsForPartialTopOfRange() = runBlocking {
        val sessionId = device.repository.startSessionFromRoutine("seed:routine-push")
        val bench = device.repository.sessionExercises(sessionId)
            .first { it.exerciseId == "builtin:bench-press" }
        val sets = device.repository.sessionSets(sessionId).filter { it.sessionExerciseId == bench.id }
        val reps = listOf(12, 12, 10)
        sets.forEachIndexed { index, set ->
            device.repository.updateSetValues(set.id, 80.0, reps[index], null)
            device.repository.completeSet(set.id)
        }
        device.repository.finishSession(sessionId)

        val next = device.repository.startSessionFromRoutine("seed:routine-push")
        val snapshot = device.repository.lastFinishedSnapshot("builtin:bench-press", next)
        val cue = com.ironlog.app.domain.Progression.evaluate(
            programmedSets = 3,
            repMin = 8,
            repMax = 12,
            incrementKg = 2.5,
            lastSession = snapshot
        )
        assertTrue(cue is com.ironlog.app.domain.ProgressionCue.AimForAnotherRep)
        assertEquals(11, (cue as com.ironlog.app.domain.ProgressionCue.AimForAnotherRep).targetReps)
    }

    @Test
    fun backupExportAndImportRoundTrip() = runBlocking {
        val sessionId = device.repository.startSessionFromRoutine("seed:routine-push")
        val bench = device.repository.sessionExercises(sessionId)
            .first { it.exerciseId == "builtin:bench-press" }
        val sets = device.repository.sessionSets(sessionId).filter { it.sessionExerciseId == bench.id }
        sets.forEach { device.repository.updateSetValues(it.id, 80.0, 10, null) }
        sets.forEach { device.repository.completeSet(it.id) }
        device.repository.finishSession(sessionId)

        val backup = device.repository.exportBackup()
        assertTrue(backup.sessions.isNotEmpty())
        assertTrue(backup.sets.isNotEmpty())

        // Import into a second, empty device.
        val other = TestDevice("other", "device-B")
        try {
            val imported = other.repository.importBackup(backup)
            assertTrue(imported > 0)
            val history = other.repository.exerciseHistory()
            assertTrue(history.any { it.exerciseId == "builtin:bench-press" })
            assertEquals(80.0, history.first { it.exerciseId == "builtin:bench-press" }
                .workingSets.first().weightKg, 0.001)
        } finally {
            other.close()
        }
    }

    // ---------------------------------------------------------------- standalone exercise flow

    @Test
    fun trainCategoriesHaveBroadListsAndSeedingIsIncremental() = runBlocking {
        val exercises = device.repository.observeExercises().first()
        listOf("CHEST", "SHOULDERS", "BACK").forEach { muscle ->
            assertTrue(
                "$muscle should offer a broad list",
                exercises.count { it.primaryMuscle == muscle } >= 10
            )
        }
        // The Arm collection gathers biceps, triceps and forearms into one dropdown.
        val armExercises = exercises.filter {
            it.primaryMuscle in setOf("BICEPS", "TRICEPS", "FOREARMS")
        }
        assertTrue("Arm should offer a broad list", armExercises.size >= 20)
        assertTrue(armExercises.any { it.id == "builtin:dumbbell-curl" })
        assertTrue(armExercises.any { it.id == "builtin:preacher-curl" })
        assertTrue(armExercises.any { it.id == "builtin:overhead-triceps-extension" })
        assertTrue(armExercises.any { it.id == "builtin:farmers-carry" })
        val count = exercises.size
        // Seeding again (for example after an app update) must not duplicate exercises.
        device.repository.seedIfNeeded()
        assertEquals(count, device.repository.observeExercises().first().size)

        // Every existing exercise keeps its stable id.
        assertEquals("Barbell Bench Press", exercises.first { it.id == "builtin:bench-press" }.name)
        assertEquals("Pull-Up", exercises.first { it.id == "builtin:pull-up" }.name)
    }

    @Test
    fun standaloneExerciseStartsWithRoundOneAndAddsMoreRounds() = runBlocking {
        val sessionId = device.repository.startExerciseSession("builtin:bench-press")
        val session = device.repository.inProgressSession()!!
        assertEquals(sessionId, session.id)
        assertEquals("Barbell Bench Press", session.routineName)

        val exercises = device.repository.sessionExercises(sessionId)
        assertEquals(1, exercises.size)
        assertEquals("builtin:bench-press", exercises.single().exerciseId)

        var sets = device.repository.sessionSets(sessionId).sortedBy { it.position }
        assertEquals("Round 1 is the default row", 1, sets.size)
        assertEquals(0, sets.single().position)
        assertEquals(SetType.WORKING.name, sets.single().type)

        device.repository.addSet(exercises.single().id, SetType.WORKING)
        sets = device.repository.sessionSets(sessionId).sortedBy { it.position }
        assertEquals(listOf(0, 1), sets.map { it.position })
    }

    @Test
    fun doneFinishesExerciseAndRecordsOnlyRoundsWithReps() = runBlocking {
        val sessionId = device.repository.startExerciseSession("builtin:bench-press")
        val se = device.repository.sessionExercises(sessionId).single()
        device.repository.addSet(se.id, SetType.WORKING)
        device.repository.addSet(se.id, SetType.WORKING)
        val sets = device.repository.sessionSets(sessionId).sortedBy { it.position }

        // Rounds 1 and 2 are filled in; round 3 is left blank.
        device.repository.updateSetValues(sets[0].id, 80.0, 10, null)
        device.repository.updateSetValues(sets[1].id, 80.0, 8, null)

        assertTrue(device.repository.finishExerciseSession(sessionId))
        assertNull("Done closes the in-progress session", device.repository.inProgressSession())

        val history = device.repository.exerciseHistory()
        assertEquals(1, history.size)
        val logged = history.single()
        assertEquals("builtin:bench-press", logged.exerciseId)
        assertEquals(listOf(10, 8), logged.workingSets.map { it.reps })
        assertTrue(logged.workingSets.all { it.weightKg == 80.0 && it.completed })
    }

    @Test
    fun doneWithNoRepsDoesNotFinishOrRecordAnEmptyExercise() = runBlocking {
        val sessionId = device.repository.startExerciseSession("builtin:bench-press")
        val set = device.repository.sessionSets(sessionId).single()
        device.repository.updateSetValues(set.id, 80.0, 0, null)

        assertFalse(device.repository.finishExerciseSession(sessionId))
        assertNotNull(device.repository.inProgressSession())
        assertTrue(device.repository.exerciseHistory().isEmpty())
    }

    @Test
    fun previousResultsForStandaloneExerciseAlignToRounds() = runBlocking {
        val first = device.repository.startExerciseSession("builtin:bench-press")
        val se = device.repository.sessionExercises(first).single()
        device.repository.addSet(se.id, SetType.WORKING)
        device.repository.addSet(se.id, SetType.WORKING)
        val sets = device.repository.sessionSets(first).sortedBy { it.position }
        listOf(10, 9, 8).forEachIndexed { index, reps ->
            device.repository.updateSetValues(sets[index].id, 80.0, reps, null)
        }
        assertTrue(device.repository.finishExerciseSession(first))

        val second = device.repository.startExerciseSession("builtin:bench-press")
        val previous = device.repository.previousResults("builtin:bench-press", second)!!
        assertEquals(listOf(10, 9, 8), previous.working.map { it.reps })
        assertEquals(10, previous.forRow(SetType.WORKING, 0)!!.reps)
        assertEquals(8, previous.forRow(SetType.WORKING, 2)!!.reps)
    }

    @Test
    fun deleteFinishedEntryRemovesItFromHistoryAndWritesSyncTombstones() = runBlocking {
        val older = device.repository.startExerciseSession("builtin:bench-press")
        val olderSet = device.repository.sessionSets(older).single()
        device.repository.updateSetValues(olderSet.id, 80.0, 10, null)
        assertTrue(device.repository.finishExerciseSession(older))

        val newer = device.repository.startExerciseSession("builtin:bench-press")
        val newerSe = device.repository.sessionExercises(newer).single()
        device.repository.addSet(newerSe.id, SetType.WORKING)
        val newerSets = device.repository.sessionSets(newer).sortedBy { it.position }
        device.repository.updateSetValues(newerSets[0].id, 85.0, 8, null)
        device.repository.updateSetValues(newerSets[1].id, 85.0, 7, null)
        assertTrue(device.repository.finishExerciseSession(newer))

        device.repository.deleteFinishedEntry(newer)

        // Only the older entry remains in history and no session became in-progress.
        assertNull(device.repository.inProgressSession())
        val history = device.repository.exerciseHistory()
        assertEquals(listOf(older), history.map { it.sessionId })

        // Tombstones exist for session, session exercise and sets (for sync propagation).
        val backup = device.repository.exportBackup()
        assertTrue(backup.sessions.first { it.id == newer }.sync.deleted)
        assertTrue(backup.sessionExercises.filter { it.sessionId == newer }.all { it.sync.deleted })
        assertTrue(backup.sets.filter { it.sessionId == newer }.all { it.sync.deleted })
        // Older entry untouched.
        assertFalse(backup.sessions.first { it.id == older }.sync.deleted)
    }

    @Test
    fun saveEditedSessionUpdatesRoundsAndKeepsOriginalDate() = runBlocking {
        val sessionId = device.repository.startExerciseSession("builtin:bench-press")
        val se = device.repository.sessionExercises(sessionId).single()
        device.repository.addSet(se.id, SetType.WORKING)
        val sets = device.repository.sessionSets(sessionId).sortedBy { it.position }
        device.repository.updateSetValues(sets[0].id, 80.0, 10, null)
        device.repository.updateSetValues(sets[1].id, 80.0, 8, null)
        assertTrue(device.repository.finishExerciseSession(sessionId))
        val originalSession = device.repository.observeInProgressSessionOnce(sessionId)!!
        val originalFinishedAt = originalSession.finishedAt!!

        // Simulate Edit page: change round 1, clear round 2's reps, add one filled and one blank round.
        device.repository.updateSetWeight(sets[0].id, 92.5)
        device.repository.updateSetReps(sets[0].id, 12)
        device.repository.updateSetReps(sets[1].id, 0)
        device.repository.addSet(se.id, SetType.WORKING)
        device.repository.addSet(se.id, SetType.WORKING)
        val nowSets = device.repository.sessionSets(sessionId).sortedBy { it.position }
        val filledNew = nowSets.first { it.id != sets[0].id && it.id != sets[1].id }
        device.repository.updateSetValues(filledNew.id, 100.0, 5, null)

        assertTrue(device.repository.saveEditedSession(sessionId))

        val savedSession = device.repository.observeInProgressSessionOnce(sessionId)!!
        assertEquals("Original finish date must not change", originalFinishedAt, savedSession.finishedAt)
        assertEquals(originalSession.startedAt, savedSession.startedAt)
        assertNull("Edited entry never becomes an in-progress session", device.repository.inProgressSession())

        val logged = device.repository.exerciseHistory().single()
        assertEquals(listOf(0, 1), logged.workingSets.map { it.position })
        assertEquals(listOf(12, 5), logged.workingSets.map { it.reps })
        assertEquals(listOf(92.5, 100.0), logged.workingSets.map { it.weightKg })
        assertTrue(logged.workingSets.all { it.completed })

        // Blank rounds were tombstoned, not left in history.
        val backup = device.repository.exportBackup()
        val blankIds = nowSets.map { it.id }.filter { id ->
            logged.workingSets.none { it.id == id }
        }
        assertTrue(blankIds.isNotEmpty())
        assertTrue(backup.sets.filter { it.id in blankIds }.all { it.sync.deleted })

        // Saving with all reps cleared fails and leaves the entry intact.
        logged.workingSets.forEach { device.repository.updateSetReps(it.id, 0) }
        assertFalse(device.repository.saveEditedSession(sessionId))
    }

    @Test
    fun restoreSessionSnapshotDiscardsUnsavedEditsOnCancel() = runBlocking {
        val sessionId = device.repository.startExerciseSession("builtin:bench-press")
        val se = device.repository.sessionExercises(sessionId).single()
        device.repository.addSet(se.id, SetType.WORKING)
        val sets = device.repository.sessionSets(sessionId).sortedBy { it.position }
        device.repository.updateSetValues(sets[0].id, 80.0, 10, null)
        device.repository.updateSetValues(sets[1].id, 80.0, 8, null)
        assertTrue(device.repository.finishExerciseSession(sessionId))

        val originalSession = device.repository.observeInProgressSessionOnce(sessionId)!!
        val originalSets = device.repository.sessionSets(sessionId)

        // Unsaved changes: edit weight/reps, remove round 2, add round 3 with values.
        device.repository.updateSetWeight(sets[0].id, 120.0)
        device.repository.updateSetReps(sets[0].id, 4)
        device.repository.deleteSetById(sets[1].id)
        device.repository.addSet(se.id, SetType.WORKING)
        val added = device.repository.sessionSets(sessionId).first { it.id !in sets.map { s -> s.id } }
        device.repository.updateSetValues(added.id, 60.0, 15, null)

        // User taps X / Cancel without saving.
        device.repository.restoreSessionSnapshot(sessionId, originalSession, originalSets)

        val afterSession = device.repository.observeInProgressSessionOnce(sessionId)!!
        assertEquals(originalSession.finishedAt, afterSession.finishedAt)
        val restored = device.repository.sessionSets(sessionId).sortedBy { it.position }
        assertEquals(sets.map { it.id }, restored.map { it.id })
        assertEquals(listOf(80.0, 80.0), restored.map { it.weightKg })
        assertEquals(listOf(10, 8), restored.map { it.reps })
        assertTrue(restored.all { it.completed })
        assertNull(device.repository.inProgressSession())
        // Added round 3 is tombstoned rather than hard-deleted.
        assertTrue(device.repository.exportBackup().sets.first { it.id == added.id }.sync.deleted)
    }
}
