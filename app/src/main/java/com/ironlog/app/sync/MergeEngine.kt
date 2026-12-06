package com.ironlog.app.sync

/**
 * Pure, storage-agnostic three-way merge.
 *
 * For every record the merge base is the revision this device last shared with Drive
 * ([LocalSyncRecord.syncedRevId]). That yields four cases:
 *
 *  - local unchanged, remote changed -> adopt remote (covers edits and deletions from the
 *    other device)
 *  - local changed, remote unchanged -> publish local
 *  - both unchanged                  -> nothing to do
 *  - both changed                    -> conflict; both versions are preserved
 *
 * Deletions are tombstones (records with `deleted = true`), so "preserve intentional
 * deletions" falls out of the same rule: a tombstone is just another revision.
 *
 * The merged document is always the union of both sides' keys, so a record that exists on
 * only one side is never dropped.
 */
object MergeEngine {

    data class CollectionMerge(
        val merged: Map<String, SyncRecord>,
        val toApplyLocally: List<SyncRecord>,
        val toPush: List<SyncRecord>,
        val conflicts: List<ConflictPayload>
    )

    private fun sameContent(a: SyncRecord, b: SyncRecord): Boolean =
        a.deleted == b.deleted && a.payload == b.payload

    fun mergeCollection(
        collection: String,
        local: Map<String, LocalSyncRecord>,
        remote: Map<String, SyncRecord>,
        deviceId: String,
        now: Long,
        existingConflictIds: Set<String> = emptySet()
    ): CollectionMerge {
        val merged = LinkedHashMap<String, SyncRecord>()
        val toApply = mutableListOf<SyncRecord>()
        val toPush = mutableListOf<SyncRecord>()
        val conflicts = mutableListOf<ConflictPayload>()

        for (id in (local.keys + remote.keys)) {
            val localEntry = local[id]
            val l = localEntry?.record
            val r = remote[id]

            when {
                l == null && r != null -> {
                    // Remote-only. A fresh install lands here and pulls existing history.
                    merged[id] = r
                    toApply += r
                }

                l != null && r == null -> {
                    // Local-only. Remote has never seen it, so publish rather than drop.
                    merged[id] = l
                    toPush += l
                }

                l != null && r != null -> {
                    val base = localEntry.syncedRevId
                    val localChanged = l.revId != base
                    val remoteChanged = r.revId != base

                    when {
                        !localChanged && !remoteChanged -> {
                            // Already in agreement. Keep the newer revision id for stability.
                            val winner = if (l.rev >= r.rev) l else r
                            merged[id] = winner
                            if (winner !== l) toApply += winner
                        }

                        !localChanged && remoteChanged -> {
                            merged[id] = r
                            toApply += r
                        }

                        localChanged && !remoteChanged -> {
                            merged[id] = l
                            toPush += l
                        }

                        // Both sides moved off the same base.
                        sameContent(l, r) -> {
                            val winner = if (l.rev >= r.rev) l else r
                            merged[id] = winner
                            if (winner === l) toPush += l else toApply += winner
                        }

                        else -> {
                            // Genuine concurrent edit. Local stays as the provisional value and
                            // both versions are preserved for the user to choose between.
                            merged[id] = l
                            toPush += l
                            val cid = conflictRecordId(collection, id)
                            if (cid !in existingConflictIds) {
                                conflicts += ConflictPayload(
                                    collection = collection,
                                    recordId = id,
                                    versions = listOf(
                                        ConflictVersion(l.deviceId, l.revId, l.deleted, l.payload),
                                        ConflictVersion(r.deviceId, r.revId, r.deleted, r.payload)
                                    ).sortedBy { it.deviceId }
                                )
                            }
                        }
                    }
                }
            }
        }

        return CollectionMerge(merged, toApply, toPush, conflicts)
    }

    data class DocumentMerge(
        val merged: SyncDocument,
        val toApplyLocally: Map<String, List<SyncRecord>>,
        val toPush: Map<String, List<SyncRecord>>,
        val conflicts: List<ConflictPayload>
    ) {
        val hasLocalChanges: Boolean get() = toApplyLocally.values.any { it.isNotEmpty() }
        val hasRemoteChanges: Boolean get() = toPush.values.any { it.isNotEmpty() }
    }

    /**
     * @param pullOnly when true nothing is published. Used for the guard that stops a fresh
     *        installation from overwriting an existing Drive history.
     */
    fun mergeDocuments(
        local: Map<String, Map<String, LocalSyncRecord>>,
        remote: SyncDocument,
        deviceId: String,
        now: Long,
        existingConflictIds: Set<String> = emptySet(),
        pullOnly: Boolean = false
    ): DocumentMerge {
        val mergedCollections = LinkedHashMap<String, Map<String, SyncRecord>>()
        val toApply = LinkedHashMap<String, MutableList<SyncRecord>>()
        val toPush = LinkedHashMap<String, MutableList<SyncRecord>>()
        val conflicts = mutableListOf<ConflictPayload>()

        val collectionNames = (local.keys + remote.collections.keys + SyncCollections.ALL)
            .distinct()
            .sortedBy { SyncCollections.ALL.indexOf(it).let { i -> if (i < 0) Int.MAX_VALUE else i } }

        for (collection in collectionNames) {
            val result = mergeCollection(
                collection = collection,
                local = local[collection].orEmpty(),
                remote = remote.records(collection),
                deviceId = deviceId,
                now = now,
                existingConflictIds = existingConflictIds
            )
            mergedCollections[collection] = result.merged
            if (result.toApplyLocally.isNotEmpty()) {
                toApply[collection] = result.toApplyLocally.toMutableList()
            }
            if (!pullOnly && result.toPush.isNotEmpty()) {
                toPush[collection] = result.toPush.toMutableList()
            }
            conflicts += result.conflicts
        }

        var mergedDocument = SyncDocument(collections = mergedCollections)

        if (conflicts.isNotEmpty()) {
            // Conflicts live in their own collection so both devices can see both versions.
            val conflictRecords = LinkedHashMap(mergedDocument.records(SyncCollections.CONFLICTS))
            for (conflict in conflicts) {
                val id = conflictRecordId(conflict.collection, conflict.recordId)
                if (conflictRecords.containsKey(id)) continue
                val record = SyncRecord(
                    id = id,
                    rev = 1L,
                    revId = SyncRecord.revIdOf(deviceId, 1L),
                    updatedAt = now,
                    deleted = false,
                    deviceId = deviceId,
                    payload = SyncJson.encode(ConflictPayload.serializer(), conflict)
                )
                conflictRecords[id] = record
                toApply.getOrPut(SyncCollections.CONFLICTS) { mutableListOf() } += record
                toPush.getOrPut(SyncCollections.CONFLICTS) { mutableListOf() } += record
            }
            mergedDocument = SyncDocument(
                collections = mergedCollections + (SyncCollections.CONFLICTS to conflictRecords)
            )
        }

        return DocumentMerge(mergedDocument, toApply, toPush, conflicts)
    }
}
