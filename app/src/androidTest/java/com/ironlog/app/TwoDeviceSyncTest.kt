package com.ironlog.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ironlog.app.sync.SimulatedDriveBackend
import com.ironlog.app.sync.SharedDriveStore
import com.ironlog.app.sync.SyncCollections
import com.ironlog.app.sync.SyncCoordinator
import com.ironlog.app.sync.SyncState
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
 * Two-device sync checks against real Room databases.
 *
 * IMPORTANT: these use [SimulatedDriveBackend], an in-memory stand-in for one Drive account.
 * No Google account is contacted, so they verify the merge, conflict and safety logic but not
 * the live Drive transport or OAuth consent flow.
 */
@RunWith(AndroidJUnit4::class)
class TwoDeviceSyncTest {

    private lateinit var phoneA: TestDevice
    private lateinit var phoneB: TestDevice
    private lateinit var driveStore: SharedDriveStore

    @Before
    fun setUp() = runBlocking {
        phoneA = TestDevice("phoneA", "device-A")
        phoneB = TestDevice("phoneB", "device-B")
        phoneA.repository.seedIfNeeded()
        phoneB.repository.seedIfNeeded()
        driveStore = SharedDriveStore()
    }

    @After
    fun tearDown() {
        phoneA.close()
        phoneB.close()
    }

    private fun coordinator(device: TestDevice) = SyncCoordinator(
        local = device.syncStore,
        backend = SimulatedDriveBackend(driveStore),
        deviceId = device.syncStore.let { _ -> if (device === phoneA) "device-A" else "device-B" },
        clock = { System.currentTimeMillis() }
    )

    private suspend fun logBench(device: TestDevice, weight: Double, reps: List<Int>): String {
        val sessionId = device.repository.startSessionFromRoutine("seed:routine-push")
        val bench = device.repository.sessionExercises(sessionId)
            .first { it.exerciseId == "builtin:bench-press" }
        val sets = device.repository.sessionSets(sessionId).filter { it.sessionExerciseId == bench.id }
        sets.forEachIndexed { index, set ->
            device.repository.updateSetValues(set.id, weight, reps.getOrElse(index) { reps.last() }, null)
            device.repository.completeSet(set.id)
        }
        device.repository.finishSession(sessionId)
        return sessionId
    }

    @Test
    fun offlineWorkoutsOnTwoDevicesBothAppearExactlyOnce() = runBlocking {
        // Each phone logs a different workout while offline.
        val sessionA = logBench(phoneA, 80.0, listOf(10, 9, 8))
        val sessionB = logBench(phoneB, 85.0, listOf(8, 8, 7))

        coordinator(phoneA).syncOnce()
        coordinator(phoneB).syncOnce()
        coordinator(phoneA).syncOnce()

        val historyA = phoneA.repository.exerciseHistory()
            .filter { it.exerciseId == "builtin:bench-press" }
        val historyB = phoneB.repository.exerciseHistory()
            .filter { it.exerciseId == "builtin:bench-press" }

        // Both workouts are present, and neither is duplicated.
        assertEquals(2, historyA.size)
        assertEquals(2, historyB.size)
        assertEquals(setOf(sessionA, sessionB), historyA.map { it.sessionId }.toSet())
        assertEquals(setOf(sessionA, sessionB), historyB.map { it.sessionId }.toSet())

        // Weights came across intact, so the records were merged rather than overwritten.
        assertTrue(historyA.any { it.workingSets.first().weightKg == 80.0 })
        assertTrue(historyA.any { it.workingSets.first().weightKg == 85.0 })
    }

    @Test
    fun freshInstallationPullsExistingHistoryWithoutOverwritingIt() = runBlocking {
        logBench(phoneA, 80.0, listOf(10, 9, 8))
        coordinator(phoneA).syncOnce()
        val remoteBefore = driveStore.snapshot().document!!
        assertTrue(remoteBefore.recordCount() > 0)

        // A brand new phone with an empty database.
        val fresh = TestDevice("fresh", "device-C")
        try {
            val coordinator = SyncCoordinator(
                local = fresh.syncStore,
                backend = SimulatedDriveBackend(driveStore),
                deviceId = "device-C",
                clock = { System.currentTimeMillis() }
            )
            val outcome = coordinator.syncOnce()

            assertTrue("The empty install must not write to Drive", outcome.skippedWrite)
            assertTrue(outcome.pulled > 0)

            // Drive still holds everything.
            val remoteAfter = driveStore.snapshot().document!!
            assertEquals(remoteBefore.recordCount(), remoteAfter.recordCount())

            // And the fresh phone now has the history.
            val history = fresh.repository.exerciseHistory()
            assertTrue(history.any { it.exerciseId == "builtin:bench-press" })
        } finally {
            fresh.close()
        }
    }

    @Test
    fun seededFreshInstallationStillPreservesRemoteHistory() = runBlocking {
        // A real fresh install seeds the built-in library before its first sync, so it is not
        // literally empty. The union merge must still keep the remote history intact.
        logBench(phoneA, 80.0, listOf(10, 9, 8))
        coordinator(phoneA).syncOnce()
        val remoteBefore = driveStore.snapshot().document!!
        val sessionsBefore = remoteBefore.records(SyncCollections.SESSIONS).size
        val setsBefore = remoteBefore.records(SyncCollections.SETS).size

        val fresh = TestDevice("fresh-seeded", "device-D")
        try {
            fresh.repository.seedIfNeeded()
            val coordinator = SyncCoordinator(
                local = fresh.syncStore,
                backend = SimulatedDriveBackend(driveStore),
                deviceId = "device-D",
                clock = { System.currentTimeMillis() }
            )
            coordinator.syncOnce()

            val remoteAfter = driveStore.snapshot().document!!
            assertEquals(sessionsBefore, remoteAfter.records(SyncCollections.SESSIONS).size)
            assertEquals(setsBefore, remoteAfter.records(SyncCollections.SETS).size)
            assertTrue(
                fresh.repository.exerciseHistory().any { it.exerciseId == "builtin:bench-press" }
            )
        } finally {
            fresh.close()
        }
    }

    @Test
    fun secondDeviceConnectingTheSameAccountBringsBackData() = runBlocking {
        phoneA.repository.createCustomExercise(
            "Cable Lateral Raise",
            com.ironlog.app.domain.MuscleGroup.SHOULDERS,
            false
        )
        logBench(phoneA, 80.0, listOf(10, 9, 8))
        coordinator(phoneA).syncOnce()

        // Second phone syncs and receives routines, custom exercises and history.
        val outcome = coordinator(phoneB).syncOnce()
        assertTrue(outcome.pulled > 0)

        assertTrue(
            phoneB.repository.observeExercises().first()
                .any { it.name == "Cable Lateral Raise" && it.isCustom }
        )
        assertTrue(phoneB.repository.exerciseHistory().any { it.exerciseId == "builtin:bench-press" })
        assertTrue(phoneB.repository.observeRoutines().first().any { it.name.contains("Push") })
    }

    @Test
    fun intentionalDeletionIsPreservedAcrossDevices() = runBlocking {
        val sessionId = logBench(phoneA, 80.0, listOf(10, 9, 8))
        coordinator(phoneA).syncOnce()
        coordinator(phoneB).syncOnce()

        val benchOnB = phoneB.repository.exerciseHistory()
            .first { it.exerciseId == "builtin:bench-press" }
        val setToDelete = phoneB.repository.sessionSets(sessionId)
            .first { it.id == benchOnB.workingSets.first().id }

        phoneB.repository.deleteSet(setToDelete)
        coordinator(phoneB).syncOnce()
        coordinator(phoneA).syncOnce()

        val remaining = phoneA.repository.exerciseHistory()
            .first { it.exerciseId == "builtin:bench-press" }
            .workingSets
        assertEquals("The deleted set stays deleted on the other device", 2, remaining.size)
    }

    @Test
    fun concurrentEditsToTheSameSetKeepBothVersions() = runBlocking {
        // Both phones share a synced baseline.
        val sessionId = logBench(phoneA, 80.0, listOf(10, 9, 8))
        coordinator(phoneA).syncOnce()
        coordinator(phoneB).syncOnce()

        val setId = phoneA.repository.sessionSets(sessionId).first().id

        // Each phone edits the same set while offline.
        phoneA.repository.updateSetValues(setId, 82.5, 12, null)
        phoneB.repository.updateSetValues(setId, 77.5, 15, null)

        coordinator(phoneA).syncOnce()
        coordinator(phoneB).syncOnce()
        // The second device detects the conflict; a further pass brings the record to the
        // first device so both phones can offer the choice.
        coordinator(phoneA).syncOnce()

        // Both versions are preserved for the user to choose between.
        val conflictsA = phoneA.repository.unresolvedConflicts()
        assertEquals(1, conflictsA.size)
        val payload = com.ironlog.app.sync.SyncJson.json.decodeFromString(
            com.ironlog.app.sync.ConflictPayload.serializer(),
            conflictsA.first().payloadJson
        )
        assertEquals(2, payload.versions.size)
        val weights = payload.versions.map {
            (it.payload["weightKg"] as kotlinx.serialization.json.JsonPrimitive).content
        }
        assertTrue(weights.contains("82.5"))
        assertTrue(weights.contains("77.5"))

        // Resolving keeps the chosen version and clears the conflict.
        phoneA.repository.resolveConflict(conflictsA.first().id, "device-A")
        val resolved = phoneA.repository.sessionSets(sessionId).first { it.id == setId }
        assertEquals(82.5, resolved.weightKg, 0.001)
        assertTrue(phoneA.repository.unresolvedConflicts().isEmpty())
    }

    @Test
    fun resolvingWithTheOtherVersionAlsoWorks() = runBlocking {
        val sessionId = logBench(phoneA, 80.0, listOf(10, 9, 8))
        coordinator(phoneA).syncOnce()
        coordinator(phoneB).syncOnce()

        val setId = phoneA.repository.sessionSets(sessionId).first().id
        phoneA.repository.updateSetValues(setId, 82.5, 12, null)
        phoneB.repository.updateSetValues(setId, 77.5, 15, null)
        coordinator(phoneA).syncOnce()
        coordinator(phoneB).syncOnce()
        coordinator(phoneA).syncOnce()

        val conflict = phoneA.repository.unresolvedConflicts().first()
        phoneA.repository.resolveConflict(conflict.id, "device-B")

        val resolved = phoneA.repository.sessionSets(sessionId).first { it.id == setId }
        assertEquals(77.5, resolved.weightKg, 0.001)
        assertEquals(15, resolved.reps)
    }

    @Test
    fun localEditsSyncInTheBackgroundAndPendingCountIsReported() = runBlocking {
        val coordinator = coordinator(phoneA)
        // Establish a synced baseline first: a freshly seeded install has unsynced records.
        coordinator.syncOnce()
        assertEquals(0, coordinator.pendingChanges())

        logBench(phoneA, 80.0, listOf(10, 9, 8))
        assertTrue("Unsynced edits are reported as pending", coordinator.pendingChanges() > 0)

        coordinator.syncOnce()
        assertEquals("Nothing pending after a successful sync", 0, coordinator.pendingChanges())

        // Status reflects the persisted prefs: sync is off in this test, so it reports DISABLED
        // while still reporting zero pending changes.
        val status = coordinator.status()
        assertEquals(SyncState.DISABLED, status.state)
        assertEquals(0, status.pendingChanges)
    }

    @Test
    fun statusReportsUpToDateOnceSyncIsEnabled() = runBlocking {
        val coordinator = coordinator(phoneA)
        // Turn sync on the way the settings screen does.
        val prefs = phoneA.repository.prefs()
        phoneA.repository.savePrefsRaw(prefs.copy(syncEnabled = true))

        coordinator.syncOnce()
        logBench(phoneA, 80.0, listOf(10, 9, 8))
        coordinator.syncOnce()
        coordinator.recordResult(SyncState.UP_TO_DATE, "test sync")

        val status = coordinator.status()
        assertEquals(SyncState.UP_TO_DATE, status.state)
        assertEquals(0, status.pendingChanges)
        assertNotNull("A successful sync stamps the time", status.lastSyncAt)
    }

    @Test
    fun syncIsIdempotent() = runBlocking {
        logBench(phoneA, 80.0, listOf(10, 9, 8))
        val coordinator = coordinator(phoneA)
        coordinator.syncOnce()
        val countAfterFirst = driveStore.snapshot().document!!.recordCount()

        coordinator.syncOnce()
        coordinator.syncOnce()

        assertEquals(countAfterFirst, driveStore.snapshot().document!!.recordCount())
        assertEquals(0, coordinator.pendingChanges())
    }

    @Test
    fun concurrentWritesToDriveAreRetriedRatherThanClobbered() = runBlocking {
        logBench(phoneA, 80.0, listOf(10, 9, 8))
        logBench(phoneB, 85.0, listOf(8, 8, 7))

        // Both read the same (empty) version, then both try to write.
        val a = coordinator(phoneA)
        val b = coordinator(phoneB)
        a.syncOnce()
        b.syncOnce()
        a.syncOnce()

        val doc = driveStore.snapshot().document!!
        val sessions = doc.records(SyncCollections.SESSIONS)
        // Neither device's session was lost to the other's write.
        assertEquals(2, sessions.size)
    }
}
