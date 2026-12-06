package com.ironlog.app.sync

import java.util.concurrent.atomic.AtomicLong

/**
 * In-memory store standing in for one Drive account.
 *
 * It reproduces the two behaviours that matter for correctness:
 *  - optimistic concurrency: a write with a stale expected version is rejected
 *  - a shared account: two [SimulatedDriveBackend] handles over one [SharedDriveStore] model
 *    two phones signed into the same Google account
 *
 * Nothing here contacts Google. Any check that uses this class is a simulated check.
 */
class SharedDriveStore {
    private val version = AtomicLong(0)

    @Volatile
    var document: SyncDocument? = null
        private set

    fun snapshot(): DriveBackend.Snapshot =
        DriveBackend.Snapshot(document, if (version.get() == 0L) null else version.get().toString())

    fun write(document: SyncDocument, expectedVersion: String?): String {
        synchronized(this) {
            val current = if (version.get() == 0L) null else version.get().toString()
            if (current != expectedVersion) {
                throw DriveVersionConflictException(expectedVersion, current)
            }
            this.document = document
            return version.incrementAndGet().toString()
        }
    }

    /** Test helper: replace the document without version checks. */
    fun forceWrite(document: SyncDocument?) {
        synchronized(this) {
            this.document = document
            version.incrementAndGet()
        }
    }
}

class SimulatedDriveBackend(
    private val store: SharedDriveStore = SharedDriveStore(),
    override val displayName: String = "Simulated Drive"
) : DriveBackend {

    override suspend fun read(): DriveBackend.Snapshot = store.snapshot()

    override suspend fun write(document: SyncDocument, expectedVersion: String?): String =
        store.write(document, expectedVersion)

    /** Exposed so tests can assert what the "server" holds. */
    fun peek(): SyncDocument? = store.document

    companion object {
        /**
         * Process-wide simulated account used by the in-app diagnostic mode. It never contacts
         * Google, and the UI always labels it as simulated.
         */
        val shared = SimulatedDriveBackend(
            SharedDriveStore(),
            "Simulated Drive (no Google account)"
        )
    }
}
