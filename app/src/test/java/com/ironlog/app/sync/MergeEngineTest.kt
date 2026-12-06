package com.ironlog.app.sync

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MergeEngineTest {

    private fun payload(vararg pairs: Pair<String, String>): JsonObject =
        JsonObject(pairs.associate { it.first to JsonPrimitive(it.second) })

    private fun record(
        id: String,
        rev: Long,
        device: String,
        parentRev: Long = rev - 1,
        deleted: Boolean = false,
        body: JsonObject = payload("v" to "x")
    ) = SyncRecord(
        id = id,
        rev = rev,
        revId = SyncRecord.revIdOf(device, rev),
        updatedAt = rev * 1000L,
        deleted = deleted,
        deviceId = device,
        payload = body
    )

    private fun local(record: SyncRecord, syncedRevId: String) =
        LocalSyncRecord(record, syncedRevId)

    // ------------------------------------------------------------ basic directions

    @Test
    fun `remote-only record is pulled`() {
        val r = record("a", 1, "B")
        val merge = MergeEngine.mergeCollection("sets", emptyMap(), mapOf("a" to r), "A", 0L)
        assertEquals(listOf(r), merge.toApplyLocally)
        assertTrue(merge.toPush.isEmpty())
        assertEquals(r, merge.merged["a"])
    }

    @Test
    fun `local-only record is pushed`() {
        val l = record("a", 1, "A")
        val merge = MergeEngine.mergeCollection("sets", mapOf("a" to local(l, "")), emptyMap(), "A", 0L)
        assertEquals(listOf(l), merge.toPush)
        assertTrue(merge.toApplyLocally.isEmpty())
    }

    @Test
    fun `remote change on an unchanged local record is applied`() {
        val base = record("a", 1, "A")
        val remoteEdit = record("a", 2, "B", parentRev = 1, body = payload("v" to "remote"))
        val merge = MergeEngine.mergeCollection(
            "sets",
            mapOf("a" to local(base, base.revId)),
            mapOf("a" to remoteEdit),
            "A",
            0L
        )
        assertEquals(listOf(remoteEdit), merge.toApplyLocally)
        assertTrue(merge.toPush.isEmpty())
    }

    @Test
    fun `local change on an unchanged remote record is pushed`() {
        val base = record("a", 1, "A")
        val localEdit = record("a", 2, "A", parentRev = 1, body = payload("v" to "local"))
        val merge = MergeEngine.mergeCollection(
            "sets",
            mapOf("a" to local(localEdit, base.revId)),
            mapOf("a" to base),
            "A",
            0L
        )
        assertEquals(listOf(localEdit), merge.toPush)
        assertTrue(merge.toApplyLocally.isEmpty())
    }

    @Test
    fun `identical records need no work`() {
        val r = record("a", 1, "A")
        val merge = MergeEngine.mergeCollection(
            "sets",
            mapOf("a" to local(r, r.revId)),
            mapOf("a" to r),
            "A",
            0L
        )
        assertTrue(merge.toApplyLocally.isEmpty())
        assertTrue(merge.toPush.isEmpty())
        assertTrue(merge.conflicts.isEmpty())
    }

    // ------------------------------------------------------------ deletions

    @Test
    fun `intentional deletion from the other device is applied`() {
        val base = record("a", 1, "A")
        val tombstone = record("a", 2, "B", parentRev = 1, deleted = true)
        val merge = MergeEngine.mergeCollection(
            "sets",
            mapOf("a" to local(base, base.revId)),
            mapOf("a" to tombstone),
            "A",
            0L
        )
        assertEquals(listOf(tombstone), merge.toApplyLocally)
        assertTrue(merge.toPush.isEmpty())
        assertTrue(merge.merged["a"]!!.deleted)
    }

    @Test
    fun `local deletion is published`() {
        val base = record("a", 1, "A")
        val tombstone = record("a", 2, "A", parentRev = 1, deleted = true)
        val merge = MergeEngine.mergeCollection(
            "sets",
            mapOf("a" to local(tombstone, base.revId)),
            mapOf("a" to base),
            "A",
            0L
        )
        assertEquals(listOf(tombstone), merge.toPush)
        assertTrue(merge.merged["a"]!!.deleted)
    }

    @Test
    fun `a deleted record is never resurrected by an older revision`() {
        val tombstone = record("a", 5, "B", parentRev = 4, deleted = true)
        val stale = record("a", 3, "A", parentRev = 2)
        val merge = MergeEngine.mergeCollection(
            "sets",
            mapOf("a" to local(tombstone, "A:4")),
            mapOf("a" to stale),
            "A",
            0L
        )
        // Local already deleted and synced; remote is an older revision, so nothing happens.
        assertTrue(merge.merged["a"]!!.deleted)
        assertTrue(merge.toApplyLocally.isEmpty())
    }

    // ------------------------------------------------------------ conflicts

    @Test
    fun `concurrent edits to the same record produce a conflict with both versions`() {
        val base = record("a", 1, "A")
        val localEdit = record("a", 2, "A", parentRev = 1, body = payload("reps" to "10"))
        val remoteEdit = record("a", 2, "B", parentRev = 1, body = payload("reps" to "12"))

        val merge = MergeEngine.mergeCollection(
            "sets",
            mapOf("a" to local(localEdit, base.revId)),
            mapOf("a" to remoteEdit),
            "A",
            0L
        )

        assertEquals(1, merge.conflicts.size)
        val conflict = merge.conflicts.first()
        assertEquals("sets", conflict.collection)
        assertEquals("a", conflict.recordId)
        assertEquals(2, conflict.versions.size)
        // Both versions survive: neither is dropped.
        assertTrue(conflict.versions.any { it.payload == payload("reps" to "10") })
        assertTrue(conflict.versions.any { it.payload == payload("reps" to "12") })
    }

    @Test
    fun `conflict versions are ordered by device so both devices agree`() {
        val base = record("a", 1, "A")
        val localEdit = record("a", 2, "A", parentRev = 1, body = payload("reps" to "10"))
        val remoteEdit = record("a", 2, "B", parentRev = 1, body = payload("reps" to "12"))

        val fromA = MergeEngine.mergeCollection(
            "sets", mapOf("a" to local(localEdit, base.revId)), mapOf("a" to remoteEdit), "A", 0L
        ).conflicts.first()
        val fromB = MergeEngine.mergeCollection(
            "sets", mapOf("a" to local(remoteEdit, base.revId)), mapOf("a" to localEdit), "B", 0L
        ).conflicts.first()

        assertEquals(fromA.versions.map { it.deviceId }, fromB.versions.map { it.deviceId })
        assertEquals(listOf("A", "B"), fromA.versions.map { it.deviceId })
    }

    @Test
    fun `delete versus edit is a conflict and both versions are kept`() {
        val base = record("a", 1, "A")
        val localDelete = record("a", 2, "A", parentRev = 1, deleted = true)
        val remoteEdit = record("a", 2, "B", parentRev = 1, body = payload("reps" to "12"))

        val merge = MergeEngine.mergeCollection(
            "sets",
            mapOf("a" to local(localDelete, base.revId)),
            mapOf("a" to remoteEdit),
            "A",
            0L
        )
        assertEquals(1, merge.conflicts.size)
        val versions = merge.conflicts.first().versions
        assertTrue(versions.any { it.deleted })
        assertTrue(versions.any { !it.deleted && it.payload == payload("reps" to "12") })
    }

    @Test
    fun `an already reported conflict is not duplicated`() {
        val base = record("a", 1, "A")
        val localEdit = record("a", 2, "A", parentRev = 1, body = payload("reps" to "10"))
        val remoteEdit = record("a", 2, "B", parentRev = 1, body = payload("reps" to "12"))

        val merge = MergeEngine.mergeCollection(
            "sets",
            mapOf("a" to local(localEdit, base.revId)),
            mapOf("a" to remoteEdit),
            "A",
            0L,
            existingConflictIds = setOf(conflictRecordId("sets", "a"))
        )
        assertTrue(merge.conflicts.isEmpty())
    }

    @Test
    fun `same content reached on both sides converges without a conflict`() {
        val base = record("a", 1, "A")
        val localEdit = record("a", 2, "A", parentRev = 1, body = payload("reps" to "12"))
        val remoteEdit = record("a", 3, "B", parentRev = 1, body = payload("reps" to "12"))

        val merge = MergeEngine.mergeCollection(
            "sets",
            mapOf("a" to local(localEdit, base.revId)),
            mapOf("a" to remoteEdit),
            "A",
            0L
        )
        assertTrue(merge.conflicts.isEmpty())
    }

    @Test
    fun `different records never conflict`() {
        val a = record("a", 1, "A")
        val b = record("b", 1, "B")
        val merge = MergeEngine.mergeCollection(
            "sets",
            mapOf("a" to local(a, "")),
            mapOf("b" to b),
            "A",
            0L
        )
        assertTrue(merge.conflicts.isEmpty())
        assertEquals(2, merge.merged.size)
        assertEquals(listOf(a), merge.toPush)
        assertEquals(listOf(b), merge.toApplyLocally)
    }

    @Test
    fun `multi step local advance is pushed without a false conflict`() {
        // Local moved 1 -> 2 -> 3 while remote still holds revision 1.
        val base = record("a", 1, "A")
        val localEdit = record("a", 3, "A", parentRev = 2, body = payload("v" to "three"))
        val merge = MergeEngine.mergeCollection(
            "sets",
            mapOf("a" to local(localEdit, base.revId)),
            mapOf("a" to base),
            "A",
            0L
        )
        assertTrue(merge.conflicts.isEmpty())
        assertEquals(listOf(localEdit), merge.toPush)
    }

    @Test
    fun `merged document is the union of both sides`() {
        val localRecord = record("a", 1, "A")
        val remoteRecord = record("b", 1, "B")
        val merge = MergeEngine.mergeDocuments(
            local = mapOf(SyncCollections.SETS to mapOf("a" to local(localRecord, ""))),
            remote = SyncDocument(collections = mapOf(SyncCollections.SETS to mapOf("b" to remoteRecord))),
            deviceId = "A",
            now = 0L
        )
        val sets = merge.merged.records(SyncCollections.SETS)
        assertTrue(sets.containsKey("a"))
        assertTrue(sets.containsKey("b"))
    }

    // ------------------------------------------------------------ pull-only guard

    @Test
    fun `pull-only mode never publishes anything`() {
        val localRecord = record("a", 1, "A")
        val remoteRecord = record("b", 1, "B")
        val merge = MergeEngine.mergeDocuments(
            local = mapOf(SyncCollections.SETS to mapOf("a" to local(localRecord, ""))),
            remote = SyncDocument(collections = mapOf(SyncCollections.SETS to mapOf("b" to remoteRecord))),
            deviceId = "A",
            now = 0L,
            pullOnly = true
        )
        assertTrue(merge.toPush.isEmpty())
        assertFalse(merge.hasRemoteChanges)
        // The remote record is still pulled in.
        assertEquals(1, merge.toApplyLocally[SyncCollections.SETS]?.size)
    }

    @Test
    fun `conflicts are written into their own collection`() {
        val base = record("a", 1, "A")
        val localEdit = record("a", 2, "A", parentRev = 1, body = payload("reps" to "10"))
        val remoteEdit = record("a", 2, "B", parentRev = 1, body = payload("reps" to "12"))

        val merge = MergeEngine.mergeDocuments(
            local = mapOf(SyncCollections.SETS to mapOf("a" to local(localEdit, base.revId))),
            remote = SyncDocument(collections = mapOf(SyncCollections.SETS to mapOf("a" to remoteEdit))),
            deviceId = "A",
            now = 5_000L
        )

        val conflicts = merge.merged.records(SyncCollections.CONFLICTS)
        assertEquals(1, conflicts.size)
        assertTrue(conflicts.containsKey(conflictRecordId(SyncCollections.SETS, "a")))
        // The conflicting record itself keeps the local version provisionally.
        assertEquals(payload("reps" to "10"), merge.merged.records(SyncCollections.SETS)["a"]!!.payload)
    }

    @Test
    fun `an empty local database pulling existing history loses nothing`() {
        val remote = SyncDocument(
            collections = mapOf(
                SyncCollections.SESSIONS to mapOf("s1" to record("s1", 1, "B")),
                SyncCollections.SETS to mapOf("x1" to record("x1", 1, "B"))
            )
        )
        val merge = MergeEngine.mergeDocuments(
            local = emptyMap(),
            remote = remote,
            deviceId = "A",
            now = 0L,
            pullOnly = true
        )
        assertTrue(merge.toPush.isEmpty())
        assertEquals(2, merge.toApplyLocally.values.sumOf { it.size })
        assertEquals(1, merge.merged.records(SyncCollections.SESSIONS).size)
        assertEquals(1, merge.merged.records(SyncCollections.SETS).size)
    }
}
