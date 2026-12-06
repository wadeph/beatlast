package com.ironlog.app.sync

/**
 * Storage abstraction for the sync document.
 *
 * Two implementations exist:
 *  - [com.ironlog.app.sync.drive.GoogleDriveBackend] talks to the real Drive appDataFolder
 *  - [SimulatedDriveBackend] keeps the document in memory for tests and offline demos
 */
interface DriveBackend {

    data class Snapshot(val document: SyncDocument?, val version: String?)

    /** Reads the document plus its version token, or a null document when none exists yet. */
    suspend fun read(): Snapshot

    /**
     * Writes the document.
     *
     * @param expectedVersion the version read earlier, or null when creating. Implementations
     *        must reject the write if the stored version moved on, so a concurrent write from
     *        another device is never silently clobbered.
     * @return the new version token
     */
    suspend fun write(document: SyncDocument, expectedVersion: String?): String

    /** Human readable name used in the UI and logs. */
    val displayName: String
}

class DriveVersionConflictException(
    val expected: String?,
    val actual: String?
) : Exception("Drive document changed: expected $expected, found $actual")

class DriveNotAuthorizedException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

class DriveUnavailableException(message: String, cause: Throwable? = null) :
    Exception(message, cause)
