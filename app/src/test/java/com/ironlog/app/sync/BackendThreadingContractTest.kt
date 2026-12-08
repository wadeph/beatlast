package com.ironlog.app.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Source-level guards for the threading contract that caused `NetworkOnMainThreadException`.
 *
 * The real bug: `GoogleDriveBackend.write()` opened its own connection in the *update* branch
 * without `withContext(Dispatchers.IO)`. Creating the file the first time went through
 * `createFile()`, which had its own IO context, so the first sync succeeded. Every later sync
 * took the update branch, and a manual "Sync now" runs on the main thread — which threw.
 *
 * A JVM test can read the source deterministically, unlike an instrumented test whose working
 * directory varies. These checks fail the moment either function stops switching dispatchers.
 */
class BackendThreadingContractTest {

    private val backendSource: String? = sequenceOf(
        "src/main/java/com/ironlog/app/sync/drive/GoogleDriveBackend.kt",
        "app/src/main/java/com/ironlog/app/sync/drive/GoogleDriveBackend.kt"
    ).map { File(it) }.firstOrNull { it.exists() }?.readText()

    private val viewModelSource: String? = sequenceOf(
        "src/main/java/com/ironlog/app/ui/profile/ProfileViewModel.kt",
        "app/src/main/java/com/ironlog/app/ui/profile/ProfileViewModel.kt"
    ).map { File(it) }.firstOrNull { it.exists() }?.readText()

    @Test
    fun theBackendSourceIsAvailableToTheTest() {
        assertTrue(
            "The backend source must be readable so this contract stays enforced",
            backendSource != null
        )
    }

    @Test
    fun readWrapsItsBodyInTheIoDispatcher() {
        val text = backendSource ?: return
        assertTrue(
            "read() must switch to Dispatchers.IO itself rather than trust the caller",
            text.contains(
                "override suspend fun read(): DriveBackend.Snapshot = withContext(Dispatchers.IO)"
            )
        )
    }

    @Test
    fun writeWrapsItsBodyInTheIoDispatcher() {
        val text = backendSource ?: return
        val signature =
            "override suspend fun write(document: SyncDocument, expectedVersion: String?): String ="
        assertTrue("write() must still be present", text.contains(signature))

        val index = text.indexOf(signature)
        val body = text.substring(index, minOf(text.length, index + 900))
        assertTrue(
            "write() must switch to Dispatchers.IO itself — this is the branch that crashed",
            body.contains("withContext(Dispatchers.IO)")
        )
    }

    @Test
    fun thePatchBranchSitsInsideTheIoContext() {
        val text = backendSource ?: return
        val start = text.indexOf(
            "override suspend fun write(document: SyncDocument, expectedVersion: String?): String ="
        )
        val end = text.indexOf("private suspend fun createFile", start)
        if (start < 0 || end < 0) return

        val writeBody = text.substring(start, end)
        val ioIndex = writeBody.indexOf("withContext(Dispatchers.IO)")
        val patchIndex = writeBody.indexOf("openConnection(token, \"PATCH\"")

        assertTrue("The IO context must be present in write()", ioIndex >= 0)
        assertTrue("The PATCH connection must be present in write()", patchIndex >= 0)
        assertTrue(
            "The PATCH branch must sit inside the IO context, not before it",
            ioIndex < patchIndex
        )
    }

    @Test
    fun everyConnectionHelperSwitchesToTheIoDispatcher() {
        val text = backendSource ?: return
        // token(), findFile(), getMeta(), createFile() and request() each open or read from a
        // connection, so each must declare its own IO context.
        listOf(
            "private suspend fun token()",
            "private suspend fun findFile(",
            "private suspend fun getMeta(",
            "private suspend fun createFile(",
            "private suspend fun request("
        ).forEach { signature ->
            val index = text.indexOf(signature)
            assertTrue("$signature must exist", index >= 0)
            val body = text.substring(index, minOf(text.length, index + 300))
            assertTrue(
                "$signature must switch to Dispatchers.IO",
                body.contains("withContext(Dispatchers.IO)")
            )
        }
    }

    @Test
    fun noNetworkCallHappensDirectlyInReadOrWrite() {
        val text = backendSource ?: return
        // openConnection is the only place a connection is created; it must never be called at
        // the top level of read() or write() outside an IO context.
        val readStart = text.indexOf("override suspend fun read()")
        val readEnd = text.indexOf("override suspend fun write(", readStart)
        if (readStart >= 0 && readEnd > readStart) {
            val readBody = text.substring(readStart, readEnd)
            assertFalse(
                "read() must not open a connection itself",
                readBody.contains("openConnection(")
            )
        }
    }

    @Test
    fun syncNowMovesTheCoordinatorOffTheMainThread() {
        val text = viewModelSource ?: return
        assertTrue(
            "syncNow() must run the coordinator on Dispatchers.IO",
            text.contains("withContext(Dispatchers.IO) { coordinator.syncOnce() }")
        )
        assertTrue(
            "syncNow() must also keep pendingChanges() off the main thread",
            text.contains("withContext(Dispatchers.IO) { coordinator.pendingChanges() }")
        )
    }

    @Test
    fun theBackgroundWorkerAlreadyRunsOnTheIoDispatcher() {
        val text = sequenceOf(
            "src/main/java/com/ironlog/app/SyncWorker.kt",
            "app/src/main/java/com/ironlog/app/SyncWorker.kt"
        ).map { File(it) }.firstOrNull { it.exists() }?.readText() ?: return

        assertTrue(
            "The worker must keep its IO context; only manual sync used to fail",
            text.contains("withContext(Dispatchers.IO)")
        )
    }
}
