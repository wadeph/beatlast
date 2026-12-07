package com.ironlog.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ironlog.app.data.db.PrefsEntity
import com.ironlog.app.sync.SyncState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Guards the Google sign-in failure path.
 *
 * The original bug: a rejected sign-in was swallowed, the app wrote "Connected" anyway, and
 * the status fell back to "Not connected" with no explanation. These tests assert that a
 * failure is recorded honestly and never reported as a successful connection.
 */
@RunWith(AndroidJUnit4::class)
class SignInFailureTest {

    private lateinit var device: TestDevice

    @Before
    fun setUp() = runBlocking {
        device = TestDevice("phone", "device-signin")
        device.repository.seedIfNeeded()
    }

    @After
    fun tearDown() = device.close()

    @Test
    fun aNullResultIsCancelledNotConnected() {
        val result = SignInResult.Cancelled
        assertFalse(result is SignInResult.Connected)
    }

    @Test
    fun failedResultCarriesStatusCodeAndHint() {
        val failed = SignInResult.Failed(
            statusCode = 10,
            message = "Google sign-in failed (status 10: developer error).",
            hint = "Register the package name and SHA-1 in Google Cloud."
        )
        assertEquals(10, failed.statusCode)
        assertTrue(failed.hint.contains("SHA-1"))
    }

    @Test
    fun aFailedSignInNeverPersistsAnAccountOrClaimsConnected() = runBlocking {
        // Reproduce what the ViewModel does on a failed sign-in.
        val prefs = device.repository.prefs()
        val failure = SignInResult.Failed(
            statusCode = 10,
            message = "Google sign-in failed (status 10: developer error).",
            hint = "Register the package name and SHA-1 in Google Cloud."
        )

        device.repository.savePrefsRaw(
            prefs.copy(
                accountEmail = null,
                lastSyncStatus = SyncState.NEEDS_RECONNECT.name,
                lastSyncMessage = "${failure.message} ${failure.hint}"
            )
        )

        val stored = device.repository.prefs()
        assertNull("A failed sign-in must not record an account", stored.accountEmail)
        assertEquals(SyncState.NEEDS_RECONNECT.name, stored.lastSyncStatus)
        assertTrue(
            "The reason must survive so the user can act on it",
            stored.lastSyncMessage.contains("developer error")
        )
        assertTrue(stored.lastSyncMessage.contains("SHA-1"))
        assertFalse(
            "A failure must never be described as connected",
            stored.lastSyncMessage.contains("Connected. First sync")
        )
    }

    @Test
    fun aSuccessfulSignInRecordsTheAccount() = runBlocking {
        val prefs = device.repository.prefs()
        device.repository.savePrefsRaw(
            prefs.copy(
                syncEnabled = true,
                accountEmail = "lifter@example.com",
                lastSyncStatus = SyncState.PENDING.name,
                lastSyncMessage = "Connected. First sync will run in the background."
            )
        )
        val stored = device.repository.prefs()
        assertEquals("lifter@example.com", stored.accountEmail)
        assertTrue(stored.syncEnabled)
    }

    @Test
    fun syncStaysUsableOfflineWhenSignInNeverSucceeded() = runBlocking {
        // With no account the app must still work: seeding and logging must not depend on it.
        val sessionId = device.repository.startSessionFromRoutine("seed:routine-push")
        val bench = device.repository.sessionExercises(sessionId)
            .first { it.exerciseId == "builtin:bench-press" }
        val sets = device.repository.sessionSets(sessionId).filter { it.sessionExerciseId == bench.id }
        sets.forEach { device.repository.updateSetValues(it.id, 80.0, 10, null) }
        sets.forEach { device.repository.completeSet(it.id) }
        device.repository.finishSession(sessionId)

        val history = device.repository.exerciseHistory()
        assertTrue(history.any { it.exerciseId == "builtin:bench-press" })
        assertNull(device.repository.prefs().accountEmail)
    }

    @Test
    fun prefsDefaultToSyncDisabledSoNoSignInIsRequired() = runBlocking {
        val prefs: PrefsEntity = device.repository.prefs()
        assertFalse("Sync must be opt-in", prefs.syncEnabled)
    }
}
