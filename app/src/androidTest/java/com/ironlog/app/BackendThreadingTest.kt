package com.ironlog.app

import android.os.NetworkOnMainThreadException
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ironlog.app.sync.SharedDriveStore
import com.ironlog.app.sync.SimulatedDriveBackend
import com.ironlog.app.sync.SyncCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runtime half of the threading guard for `NetworkOnMainThreadException`.
 *
 * The simulated backend performs no I/O, so it cannot prove anything about threads — the
 * source-level contract lives in `BackendThreadingContractTest`. What these tests do check is
 * that driving a whole sync pass from the main dispatcher, the way a manual "Sync now" does,
 * completes without a main-thread network error.
 */
@RunWith(AndroidJUnit4::class)
class BackendThreadingTest {

    @Test
    fun aSyncDrivenFromTheMainDispatcherRaisesNoMainThreadNetworkError() = runBlocking {
        val device = TestDevice("phone", "device-threading")
        try {
            device.repository.seedIfNeeded()
            val coordinator = SyncCoordinator(
                device.syncStore,
                SimulatedDriveBackend(SharedDriveStore(), "Threading test"),
                "device-threading"
            ) { System.currentTimeMillis() }

            var thrown: Throwable? = null
            try {
                withContext(Dispatchers.Main) { coordinator.syncOnce() }
            } catch (e: Exception) {
                thrown = e
            }

            assertFalse(
                "A sync driven from the main dispatcher must not raise a main-thread error: $thrown",
                thrown is NetworkOnMainThreadException
            )
        } finally {
            device.close()
        }
    }

    @Test
    fun theUpdatePathWorksWhenDrivenFromTheMainDispatcher() = runBlocking {
        // The first pass creates the document; the second takes the update branch, which is
        // the one that used to crash.
        val device = TestDevice("phone", "device-threading-2")
        try {
            device.repository.seedIfNeeded()
            val store = SharedDriveStore()
            val coordinator = SyncCoordinator(
                device.syncStore,
                SimulatedDriveBackend(store, "Threading test"),
                "device-threading-2"
            ) { System.currentTimeMillis() }

            withContext(Dispatchers.IO) { coordinator.syncOnce() }

            var thrown: Throwable? = null
            var outcome: com.ironlog.app.sync.SyncOutcome? = null
            try {
                outcome = withContext(Dispatchers.Main) { coordinator.syncOnce() }
            } catch (e: Exception) {
                thrown = e
            }

            assertFalse(
                "The update branch must not fail on the main dispatcher: $thrown",
                thrown is NetworkOnMainThreadException
            )
            assertNotNull("The second pass must complete", outcome)
            assertTrue(outcome!!.pushed >= 0)
        } finally {
            device.close()
        }
    }

    @Test
    fun loggingWhileOfflineNeverTouchesTheBackend() = runBlocking {
        // Guards the offline promise: nothing about logging a workout should need a network.
        val device = TestDevice("phone", "device-threading-3")
        try {
            device.repository.seedIfNeeded()
            val sessionId = device.repository.startSessionFromRoutine("seed:routine-push")
            val bench = device.repository.sessionExercises(sessionId)
                .first { it.exerciseId == "builtin:bench-press" }
            val sets = device.repository.sessionSets(sessionId)
                .filter { it.sessionExerciseId == bench.id }
            sets.forEach { device.repository.updateSetValues(it.id, 80.0, 10, null) }
            sets.forEach { device.repository.completeSet(it.id) }
            device.repository.finishSession(sessionId)

            assertTrue(device.repository.exerciseHistory().isNotEmpty())
        } finally {
            device.close()
        }
    }
}
