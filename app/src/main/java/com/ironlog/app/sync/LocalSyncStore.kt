package com.ironlog.app.sync

import com.ironlog.app.data.db.ConflictEntity
import com.ironlog.app.data.db.IronLogDatabase
import com.ironlog.app.data.db.PrefsEntity
import com.ironlog.app.data.db.SyncMeta
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Reads and writes the local database as sync records, and applies remote records back.
 *
 * Every local write goes through [SyncWriter] so revision bookkeeping is applied in exactly
 * one place.
 */
class LocalSyncStore(
    private val db: IronLogDatabase,
    private val deviceId: String,
    private val clock: () -> Long
) {

    /** Stamps a fresh local revision onto an entity's sync metadata. */
    fun nextMeta(previous: SyncMeta?, deleted: Boolean? = null): SyncMeta {
        val rev = (previous?.rev ?: 0L) + 1L
        return SyncMeta(
            rev = rev,
            revId = SyncRecord.revIdOf(deviceId, rev),
            // A local edit is based on whatever we last agreed with Drive.
            syncedRevId = previous?.syncedRevId ?: "",
            updatedAt = clock(),
            deviceId = deviceId,
            deleted = deleted ?: previous?.deleted ?: false
        )
    }

    suspend fun loadCollection(collection: String): Map<String, LocalSyncRecord> =
        when (collection) {
            SyncCollections.EXERCISES -> db.exerciseDao().getAllIncludingDeleted()
                .associate { it.id to LocalSyncRecord(SyncCodec.encodeExercise(it), it.sync.syncedRevId) }

            SyncCollections.ROUTINES -> db.routineDao().getAllIncludingDeleted()
                .associate { it.id to LocalSyncRecord(SyncCodec.encodeRoutine(it), it.sync.syncedRevId) }

            SyncCollections.ROUTINE_EXERCISES -> db.routineExerciseDao().getAllIncludingDeleted()
                .associate {
                    it.id to LocalSyncRecord(SyncCodec.encodeRoutineExercise(it), it.sync.syncedRevId)
                }

            SyncCollections.SESSIONS -> db.sessionDao().getAllIncludingDeleted()
                .associate { it.id to LocalSyncRecord(SyncCodec.encodeSession(it), it.sync.syncedRevId) }

            SyncCollections.SESSION_EXERCISES -> db.sessionExerciseDao().getAllIncludingDeleted()
                .associate {
                    it.id to LocalSyncRecord(SyncCodec.encodeSessionExercise(it), it.sync.syncedRevId)
                }

            SyncCollections.SETS -> db.setDao().getAllIncludingDeleted()
                .associate { it.id to LocalSyncRecord(SyncCodec.encodeSet(it), it.sync.syncedRevId) }

            SyncCollections.PREFS -> db.prefsDao().get()
                ?.let { mapOf(it.id to LocalSyncRecord(SyncCodec.encodePrefs(it), it.sync.syncedRevId)) }
                .orEmpty()

            SyncCollections.CONFLICTS -> db.conflictDao().getAllIncludingDeleted()
                .associate { it.id to LocalSyncRecord(SyncCodec.encodeConflict(it), it.sync.syncedRevId) }

            else -> emptyMap()
        }

    suspend fun loadAll(): Map<String, Map<String, LocalSyncRecord>> =
        SyncCollections.ALL.associateWith { loadCollection(it) }

    /** Applies records received from Drive. [syncedRevId] becomes the new merge base. */
    suspend fun applyRemote(collection: String, records: List<SyncRecord>) {
        if (records.isEmpty()) return
        when (collection) {
            SyncCollections.EXERCISES -> db.exerciseDao().upsertAll(
                records.map { SyncCodec.decodeExercise(it, it.revId) }
            )

            SyncCollections.ROUTINES -> db.routineDao().upsertAll(
                records.map { SyncCodec.decodeRoutine(it, it.revId) }
            )

            SyncCollections.ROUTINE_EXERCISES -> db.routineExerciseDao().upsertAll(
                records.map { SyncCodec.decodeRoutineExercise(it, it.revId) }
            )

            SyncCollections.SESSIONS -> db.sessionDao().upsertAll(
                records.map { SyncCodec.decodeSession(it, it.revId) }
            )

            SyncCollections.SESSION_EXERCISES -> db.sessionExerciseDao().upsertAll(
                records.map { SyncCodec.decodeSessionExercise(it, it.revId) }
            )

            SyncCollections.SETS -> db.setDao().upsertAll(
                records.map { SyncCodec.decodeSet(it, it.revId) }
            )

            SyncCollections.PREFS -> records.forEach { record ->
                val existing = db.prefsDao().get()
                val decoded = SyncCodec.decodePrefs(record, record.revId)
                // Device-local fields (account, sync status) are never overwritten by remote.
                db.prefsDao().upsert(
                    decoded.copy(
                        syncEnabled = existing?.syncEnabled ?: false,
                        accountEmail = existing?.accountEmail,
                        lastSyncAt = existing?.lastSyncAt,
                        lastSyncStatus = existing?.lastSyncStatus ?: "NEVER",
                        lastSyncMessage = existing?.lastSyncMessage ?: ""
                    )
                )
            }

            SyncCollections.CONFLICTS -> db.conflictDao().upsertAll(
                records.map { SyncCodec.decodeConflict(it, it.revId) }
            )
        }
    }

    /** Marks records as agreed with Drive so the next merge sees them as unchanged. */
    suspend fun markSynced(collection: String, records: List<SyncRecord>) {
        if (records.isEmpty()) return
        val ids = records.map { it.id }.toSet()
        when (collection) {
            SyncCollections.EXERCISES -> db.exerciseDao().getAllIncludingDeleted()
                .filter { it.id in ids }
                .map { it.copy(sync = it.sync.copy(syncedRevId = it.sync.revId)) }
                .let { db.exerciseDao().upsertAll(it) }

            SyncCollections.ROUTINES -> db.routineDao().getAllIncludingDeleted()
                .filter { it.id in ids }
                .map { it.copy(sync = it.sync.copy(syncedRevId = it.sync.revId)) }
                .let { db.routineDao().upsertAll(it) }

            SyncCollections.ROUTINE_EXERCISES -> db.routineExerciseDao().getAllIncludingDeleted()
                .filter { it.id in ids }
                .map { it.copy(sync = it.sync.copy(syncedRevId = it.sync.revId)) }
                .let { db.routineExerciseDao().upsertAll(it) }

            SyncCollections.SESSIONS -> db.sessionDao().getAllIncludingDeleted()
                .filter { it.id in ids }
                .map { it.copy(sync = it.sync.copy(syncedRevId = it.sync.revId)) }
                .let { db.sessionDao().upsertAll(it) }

            SyncCollections.SESSION_EXERCISES -> db.sessionExerciseDao().getAllIncludingDeleted()
                .filter { it.id in ids }
                .map { it.copy(sync = it.sync.copy(syncedRevId = it.sync.revId)) }
                .let { db.sessionExerciseDao().upsertAll(it) }

            SyncCollections.SETS -> db.setDao().getAllIncludingDeleted()
                .filter { it.id in ids }
                .map { it.copy(sync = it.sync.copy(syncedRevId = it.sync.revId)) }
                .let { db.setDao().upsertAll(it) }

            SyncCollections.PREFS -> db.prefsDao().get()?.let {
                db.prefsDao().upsert(it.copy(sync = it.sync.copy(syncedRevId = it.sync.revId)))
            }

            SyncCollections.CONFLICTS -> db.conflictDao().getAllIncludingDeleted()
                .filter { it.id in ids }
                .map { it.copy(sync = it.sync.copy(syncedRevId = it.sync.revId)) }
                .let { db.conflictDao().upsertAll(it) }
        }
    }

    suspend fun unresolvedConflictIds(): Set<String> =
        db.conflictDao().getUnresolved().map { it.id }.toSet()

    /** True when this device holds no user data at all, i.e. a brand new installation. */
    suspend fun isEmptyInstallation(): Boolean {
        val exercises = db.exerciseDao().getAllIncludingDeleted().any { it.isCustom }
        val routines = db.routineDao().getAllIncludingDeleted().isNotEmpty()
        val sessions = db.sessionDao().getAllIncludingDeleted().isNotEmpty()
        val sets = db.setDao().getAllIncludingDeleted().isNotEmpty()
        return !exercises && !routines && !sessions && !sets
    }

    suspend fun prefs(): PrefsEntity = db.prefsDao().get() ?: PrefsEntity()

    suspend fun savePrefs(prefs: PrefsEntity) = db.prefsDao().upsert(prefs)

    suspend fun saveConflict(entity: ConflictEntity) = db.conflictDao().upsert(entity)
}
