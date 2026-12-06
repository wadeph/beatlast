package com.ironlog.app.sync

import com.ironlog.app.data.db.ConflictEntity
import com.ironlog.app.data.db.PrefsEntity

enum class SyncState {
    /** Sync is switched off; everything stays local. */
    DISABLED,
    /** Enabled but no Google account connected yet. */
    NOT_CONNECTED,
    /** Working. */
    SYNCING,
    /** Last sync succeeded and nothing is pending. */
    UP_TO_DATE,
    /** Local edits exist that have not reached Drive yet. */
    PENDING,
    /** The Google account must be reconnected. */
    NEEDS_RECONNECT,
    /** Something else went wrong; see the message. */
    ERROR;

    companion object {
        /** Sentinel for "no result recorded yet", never surfaced in the UI. */
        val NEVER_FALLBACK: SyncState = NOT_CONNECTED
    }
}

data class SyncStatus(
    val state: SyncState,
    val lastSyncAt: Long?,
    val pendingChanges: Int,
    val message: String,
    val backendName: String
)

data class SyncOutcome(
    val pulled: Int,
    val pushed: Int,
    val conflicts: Int,
    val skippedWrite: Boolean
)

/**
 * Drives one sync pass: read Drive, merge with local, apply remote records locally, write the
 * merged document back.
 *
 * Two safety rules are enforced here rather than left to the merge:
 *  - a fresh installation never overwrites an existing Drive history (pull-only)
 *  - a concurrent write from another device is retried against the new version instead of
 *    being clobbered
 */
class SyncCoordinator(
    private val local: LocalSyncStore,
    private val backend: DriveBackend,
    private val deviceId: String,
    private val clock: () -> Long
) {

    companion object {
        private const val MAX_VERSION_RETRIES = 5
    }

    suspend fun syncOnce(): SyncOutcome {
        var attempt = 0
        while (true) {
            val snapshot = backend.read()
            val remote = snapshot.document ?: SyncDocument()
            val version = snapshot.version

            val localRecords = local.loadAll()
            val existingConflicts = local.unresolvedConflictIds()

            // Guard: an empty local database must never replace an existing remote history.
            val pullOnly = local.isEmptyInstallation() && !remote.isEmpty()

            val merge = MergeEngine.mergeDocuments(
                local = localRecords,
                remote = remote,
                deviceId = deviceId,
                now = clock(),
                existingConflictIds = existingConflicts,
                pullOnly = pullOnly
            )

            // Apply everything remote gave us first, so a later failure still leaves the
            // local database closer to the truth.
            var pulled = 0
            for ((collection, records) in merge.toApplyLocally) {
                local.applyRemote(collection, records)
                pulled += records.size
            }

            // Record conflicts locally so the user can choose.
            for (conflict in merge.conflicts) {
                local.saveConflict(
                    ConflictEntity(
                        id = conflictRecordId(conflict.collection, conflict.recordId),
                        collection = conflict.collection,
                        recordId = conflict.recordId,
                        payloadJson = SyncJson.json.encodeToString(
                            ConflictPayload.serializer(),
                            conflict
                        ),
                        detectedAt = clock(),
                        resolved = false,
                        sync = local.nextMeta(null)
                    )
                )
            }

            val needsWrite = merge.hasRemoteChanges || merge.merged != remote
            if (!needsWrite || pullOnly) {
                // Nothing to publish (or we deliberately refuse to).
                markPushed(merge)
                return SyncOutcome(
                    pulled = pulled,
                    pushed = 0,
                    conflicts = merge.conflicts.size,
                    skippedWrite = pullOnly
                )
            }

            try {
                backend.write(merge.merged, version)
            } catch (e: DriveVersionConflictException) {
                // Another device wrote in between. Re-read and merge again rather than
                // overwriting their work.
                attempt++
                if (attempt >= MAX_VERSION_RETRIES) throw e
                continue
            }

            markPushed(merge)
            val pushed = merge.toPush.values.sumOf { it.size }
            return SyncOutcome(
                pulled = pulled,
                pushed = pushed,
                conflicts = merge.conflicts.size,
                skippedWrite = false
            )
        }
    }

    /** After a successful write every pushed record's merge base becomes its current rev. */
    private suspend fun markPushed(merge: MergeEngine.DocumentMerge) {
        for ((collection, records) in merge.toPush) {
            local.markSynced(collection, records)
        }
    }

    /** Counts local records that differ from what Drive last confirmed. */
    suspend fun pendingChanges(): Int {
        var count = 0
        for (collection in SyncCollections.ALL) {
            val records = local.loadCollection(collection)
            count += records.values.count { it.record.revId != it.syncedRevId }
        }
        return count
    }

    /**
     * Current status. When [state] is omitted the last recorded result is used, so a
     * successful sync keeps reporting "up to date" until something new happens. Sync being
     * switched off always wins, because nothing will run while it is off.
     */
    suspend fun status(state: SyncState? = null, message: String? = null): SyncStatus {
        val prefs = local.prefs()
        val recorded = runCatching { SyncState.valueOf(prefs.lastSyncStatus) }
            .getOrDefault(SyncState.NEVER_FALLBACK)
        val resolvedState = when {
            !prefs.syncEnabled -> SyncState.DISABLED
            state != null -> state
            else -> recorded
        }
        return SyncStatus(
            state = resolvedState,
            lastSyncAt = prefs.lastSyncAt,
            pendingChanges = pendingChanges(),
            message = message ?: prefs.lastSyncMessage,
            backendName = backend.displayName
        )
    }

    suspend fun recordResult(state: SyncState, message: String) {
        val prefs = local.prefs()
        local.savePrefs(
            prefs.copy(
                lastSyncAt = if (state == SyncState.UP_TO_DATE || state == SyncState.PENDING) {
                    clock()
                } else {
                    prefs.lastSyncAt
                },
                lastSyncStatus = state.name,
                lastSyncMessage = message
            )
        )
    }

    /** Local-only prefs update that must not disturb sync bookkeeping. */
    suspend fun updatePrefs(transform: (PrefsEntity) -> PrefsEntity) {
        val current = local.prefs()
        local.savePrefs(transform(current))
    }
}
