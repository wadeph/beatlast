package com.ironlog.app.sync

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Guards the sync failure diagnosis.
 *
 * The original code wrote `e.message ?: "Sync failed."`. Several exceptions that really occur
 * during sync carry a null message, so the UI showed "Sync failed." with nothing to act on —
 * the same class of bug as the swallowed sign-in error.
 */
class SyncDiagnosticsTest {

    @Test
    fun anExceptionWithoutAMessageStillNamesItsType() {
        val described = SyncDiagnostics.describe(NullPointerException())
        assertEquals("NullPointerException", described)
        assertFalse(
            "The bare fallback must never come back",
            described == "Sync failed."
        )
    }

    @Test
    fun typeAndMessageAreBothReported() {
        val described = SyncDiagnostics.describe(IOException("connection reset"))
        assertTrue(described.contains("IOException"))
        assertTrue(described.contains("connection reset"))
    }

    @Test
    fun theCauseChainIsIncluded() {
        val root = IllegalStateException("bad token")
        val middle = IOException("request failed", root)
        val top = DriveUnavailableException("Drive request failed (403)", middle)

        val described = SyncDiagnostics.describe(top)
        assertTrue(described.contains("DriveUnavailableException"))
        assertTrue(described.contains("403"))
        assertTrue(described.contains("IOException"))
        assertTrue(described.contains("IllegalStateException"))
        assertTrue(described.contains("bad token"))
    }

    @Test
    fun aCauseWithANullMessageStillAppears() {
        val top = DriveUnavailableException("Drive request failed", NullPointerException())
        val described = SyncDiagnostics.describe(top)
        assertTrue(described.contains("NullPointerException"))
    }

    @Test
    fun aCyclicCauseChainDoesNotHang() {
        val a = IOException("first")
        val b = IOException("second", a)
        // Build a cycle artificially: a's cause points back at b.
        val cyclic = object : IOException("cyclic") {
            override val cause: Throwable get() = b
        }
        val described = SyncDiagnostics.describe(cyclic)
        assertTrue(described.contains("cyclic"))
        // Must terminate; the depth cap guarantees it.
        assertTrue(described.length < 5_000)
        assertTrue(b.cause === a)
    }

    @Test
    fun cancellationIsRecognised() {
        assertTrue(SyncDiagnostics.isCancellation(CancellationException("cancelled")))
        assertTrue(
            "A cancelled coroutine must not be recorded as a sync failure",
            SyncDiagnostics.isCancellation(kotlinx.coroutines.CancellationException())
        )
    }

    @Test
    fun realFailuresAreNotMistakenForCancellation() {
        assertFalse(SyncDiagnostics.isCancellation(IOException("network")))
        assertFalse(SyncDiagnostics.isCancellation(NullPointerException()))
        assertFalse(SyncDiagnostics.isCancellation(DriveNotAuthorizedException("reconnect")))
    }

    @Test
    fun aBlankMessageIsTreatedAsAbsent() {
        val described = SyncDiagnostics.describe(IOException("   "))
        assertEquals("IOException", described)
    }
}
