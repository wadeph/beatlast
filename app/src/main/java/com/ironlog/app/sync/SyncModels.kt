package com.ironlog.app.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * One synced record as it is stored in the Drive document.
 *
 * [revId] is globally unique per write ("deviceId:rev"), which is what makes concurrent edits
 * detectable: two writes that both descend from the same base have different [revId]s and
 * neither matches the other side's base.
 */
@Serializable
data class SyncRecord(
    val id: String,
    val rev: Long,
    val revId: String,
    val updatedAt: Long,
    val deleted: Boolean,
    val deviceId: String,
    val payload: JsonObject
) {
    companion object {
        fun revIdOf(deviceId: String, rev: Long): String = "$deviceId:$rev"
    }
}

/**
 * A local record plus the revision it was last known to share with Drive.
 *
 * [syncedRevId] is the merge base. Empty string means "never synced", which is what a record
 * created offline on this device looks like.
 */
data class LocalSyncRecord(
    val record: SyncRecord,
    val syncedRevId: String
)

/** One side of a conflict. */
@Serializable
data class ConflictVersion(
    val deviceId: String,
    val revId: String,
    val deleted: Boolean,
    val payload: JsonObject
)

/**
 * Both versions of a record that two devices edited concurrently.
 *
 * The id is derived from collection + record id and the versions are sorted by device id, so
 * both devices independently produce byte-identical content and converge instead of
 * conflicting about the conflict.
 */
@Serializable
data class ConflictPayload(
    @SerialName("collection") val collection: String,
    @SerialName("recordId") val recordId: String,
    @SerialName("versions") val versions: List<ConflictVersion>
) {
    fun versionFor(deviceId: String): ConflictVersion? = versions.firstOrNull { it.deviceId == deviceId }
}

@Serializable
data class SyncDocument(
    val schemaVersion: Int = SCHEMA_VERSION,
    val collections: Map<String, Map<String, SyncRecord>> = emptyMap()
) {
    fun records(collection: String): Map<String, SyncRecord> = collections[collection].orEmpty()

    fun isEmpty(): Boolean = collections.values.all { it.isEmpty() }

    fun recordCount(): Int = collections.values.sumOf { it.size }

    companion object {
        const val SCHEMA_VERSION = 1
    }
}

object SyncCollections {
    const val EXERCISES = "exercises"
    const val ROUTINES = "routines"
    const val ROUTINE_EXERCISES = "routineExercises"
    const val SESSIONS = "sessions"
    const val SESSION_EXERCISES = "sessionExercises"
    const val SETS = "sets"
    const val PREFS = "prefs"
    const val CONFLICTS = "conflicts"

    /** Conflicts are merged last so a conflict record is never itself reported as a conflict. */
    val ALL = listOf(
        EXERCISES, ROUTINES, ROUTINE_EXERCISES, SESSIONS, SESSION_EXERCISES, SETS, PREFS, CONFLICTS
    )

    /** Conflicts are identified deterministically so both devices converge on one entry. */
    const val CONFLICT_PREFIX = "conflict"
}

fun conflictRecordId(collection: String, recordId: String): String =
    "${SyncCollections.CONFLICT_PREFIX}/$collection/$recordId"
