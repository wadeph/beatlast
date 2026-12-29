package com.ironlog.app.data

import com.ironlog.app.data.db.ConflictEntity
import com.ironlog.app.data.db.ExerciseEntity
import com.ironlog.app.data.db.IronLogDatabase
import com.ironlog.app.data.db.PrefsEntity
import com.ironlog.app.data.db.RoutineEntity
import com.ironlog.app.data.db.RoutineExerciseEntity
import com.ironlog.app.data.db.SessionEntity
import com.ironlog.app.data.db.SessionExerciseEntity
import com.ironlog.app.data.db.SetEntity
import com.ironlog.app.data.db.SyncMeta
import com.ironlog.app.data.seed.SeedData
import com.ironlog.app.domain.ExerciseSessionSnapshot
import com.ironlog.app.domain.MuscleGroup
import com.ironlog.app.domain.PreviousResults
import com.ironlog.app.domain.ProfileSummary
import com.ironlog.app.domain.ProgressionCue
import com.ironlog.app.domain.Progression
import com.ironlog.app.domain.SetSnapshot
import com.ironlog.app.domain.SetType
import com.ironlog.app.domain.WeightUnit
import com.ironlog.app.sync.ConflictPayload
import com.ironlog.app.sync.ConflictVersion
import com.ironlog.app.sync.LocalSyncStore
import com.ironlog.app.sync.SyncCodec
import com.ironlog.app.sync.SyncCollections
import com.ironlog.app.sync.SyncJson
import com.ironlog.app.sync.SyncRecord
import com.ironlog.app.sync.conflictRecordId
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

/** A routine plus its ordered exercises, with exercise details resolved. */
data class RoutineDetail(
    val routine: RoutineEntity,
    val items: List<RoutineItem>
)

data class RoutineItem(
    val routineExercise: RoutineExerciseEntity,
    val exercise: ExerciseEntity?
)

/** One exercise inside the active session, with its sets and the previous session's results. */
data class SessionExerciseDetail(
    val sessionExercise: SessionExerciseEntity,
    val sets: List<SetEntity>,
    val previous: PreviousResults?,
    val cue: ProgressionCue?
)

data class SessionDetail(
    val session: SessionEntity,
    val exercises: List<SessionExerciseDetail>
)

/**
 * Single entry point for all training data operations.
 *
 * Every mutation writes to Room immediately and stamps a fresh sync revision, so the app is
 * fully usable offline and the sync engine can pick the change up later.
 */
class WorkoutRepository(
    private val db: IronLogDatabase,
    private val syncStore: LocalSyncStore,
    private val deviceId: String,
    private val clock: () -> Long
) {

    private val exerciseDao = db.exerciseDao()
    private val routineDao = db.routineDao()
    private val routineExerciseDao = db.routineExerciseDao()
    private val sessionDao = db.sessionDao()
    private val sessionExerciseDao = db.sessionExerciseDao()
    private val setDao = db.setDao()
    private val prefsDao = db.prefsDao()
    private val conflictDao = db.conflictDao()

    // ---------------------------------------------------------------- seeding

    /**
     * Installs the built-in exercise library (including exercises added in later releases)
     * and the editable example routines once.
     *
     * Built-ins are matched by their deterministic id against every row ever stored,
     * including tombstones, so existing data is untouched and a deleted built-in is not
     * resurrected on the next launch.
     */
    suspend fun seedIfNeeded() {
        val knownExerciseIds = exerciseDao.getAllIncludingDeleted().map { it.id }.toSet()
        val missingBuiltins = SeedData.builtinExercises.filter { it.id !in knownExerciseIds }
        if (missingBuiltins.isNotEmpty()) {
            exerciseDao.upsertAll(
                missingBuiltins.map { it.copy(sync = syncStore.nextMeta(null)) }
            )
        }
        if (routineDao.countActive() == 0) {
            for (seed in SeedData.exampleRoutines) {
                routineDao.upsert(seed.routine.copy(sync = syncStore.nextMeta(null)))
                routineExerciseDao.upsertAll(
                    seed.exercises.map { it.copy(sync = syncStore.nextMeta(null)) }
                )
            }
        }
        if (prefsDao.get() == null) {
            prefsDao.upsert(PrefsEntity(sync = syncStore.nextMeta(null)))
        }
    }

    // ---------------------------------------------------------------- prefs

    fun observePrefs(): Flow<PrefsEntity> =
        prefsDao.observe().map { it ?: PrefsEntity() }

    suspend fun prefs(): PrefsEntity = prefsDao.get() ?: PrefsEntity()

    suspend fun setUnit(unit: WeightUnit) {
        // Stored weights stay in kg; only the display unit changes.
        updatePrefs { it.copy(unit = unit.name) }
    }

    suspend fun setProgressionCueEnabled(enabled: Boolean) {
        updatePrefs { it.copy(progressionCueEnabled = enabled) }
    }

    suspend fun setDefaultIncrementKg(kg: Double) {
        updatePrefs { it.copy(defaultIncrementKg = kg) }
    }

    suspend fun setDefaultRestSeconds(seconds: Int) {
        updatePrefs { it.copy(defaultRestSeconds = seconds) }
    }

    private suspend fun updatePrefs(transform: (PrefsEntity) -> PrefsEntity) {
        val current = prefs()
        prefsDao.upsert(transform(current).copy(sync = syncStore.nextMeta(current.sync)))
    }

    suspend fun savePrefsRaw(prefs: PrefsEntity) = prefsDao.upsert(prefs)

    // ---------------------------------------------------------------- exercises

    fun observeExercises(): Flow<List<ExerciseEntity>> = exerciseDao.observeActive()

    suspend fun createCustomExercise(
        name: String,
        muscle: MuscleGroup,
        isBodyweight: Boolean
    ): String {
        val id = "custom:${UUID.randomUUID()}"
        exerciseDao.upsert(
            ExerciseEntity(
                id = id,
                name = name.trim(),
                primaryMuscle = muscle.name,
                isCustom = true,
                isBodyweight = isBodyweight,
                sync = syncStore.nextMeta(null)
            )
        )
        return id
    }

    suspend fun updateExercise(exercise: ExerciseEntity) {
        exerciseDao.upsert(exercise.copy(sync = syncStore.nextMeta(exercise.sync)))
    }

    suspend fun deleteExercise(exercise: ExerciseEntity) {
        exerciseDao.upsert(
            exercise.copy(sync = syncStore.nextMeta(exercise.sync, deleted = true))
        )
    }

    // ---------------------------------------------------------------- routines

    fun observeRoutines(): Flow<List<RoutineEntity>> = routineDao.observeActive()

    fun observeRoutineDetail(routineId: String): Flow<RoutineDetail?> =
        combine(
            routineDao.observeActive().map { list -> list.firstOrNull { it.id == routineId } },
            routineExerciseDao.observeForRoutine(routineId),
            exerciseDao.observeActive()
        ) { routine, items, exercises ->
            routine?.let {
                RoutineDetail(
                    routine = it,
                    items = items.map { item ->
                        RoutineItem(item, exercises.firstOrNull { ex -> ex.id == item.exerciseId })
                    }
                )
            }
        }

    suspend fun createRoutine(name: String): String {
        val existing = routineDao.getActive()
        val id = "routine:${UUID.randomUUID()}"
        routineDao.upsert(
            RoutineEntity(
                id = id,
                name = name.trim().ifBlank { "New routine" },
                position = existing.size,
                sync = syncStore.nextMeta(null)
            )
        )
        return id
    }

    suspend fun renameRoutine(routine: RoutineEntity, name: String) {
        routineDao.upsert(
            routine.copy(name = name.trim().ifBlank { routine.name }, sync = syncStore.nextMeta(routine.sync))
        )
    }

    suspend fun updateRoutineNotes(routine: RoutineEntity, notes: String) {
        routineDao.upsert(routine.copy(notes = notes, sync = syncStore.nextMeta(routine.sync)))
    }

    suspend fun deleteRoutine(routine: RoutineEntity) {
        routineDao.upsert(
            routine.copy(sync = syncStore.nextMeta(routine.sync, deleted = true))
        )
        routineExerciseDao.getForRoutine(routine.id).forEach { item ->
            routineExerciseDao.upsert(
                item.copy(sync = syncStore.nextMeta(item.sync, deleted = true))
            )
        }
    }

    suspend fun addExerciseToRoutine(
        routineId: String,
        exerciseId: String,
        workingSets: Int = 3,
        repMin: Int = 8,
        repMax: Int = 12,
        restSeconds: Int = 120,
        incrementKg: Double = 2.5
    ) {
        val existing = routineExerciseDao.getForRoutine(routineId)
        routineExerciseDao.upsert(
            RoutineExerciseEntity(
                id = "rex:${UUID.randomUUID()}",
                routineId = routineId,
                exerciseId = exerciseId,
                position = existing.size,
                workingSets = workingSets.coerceIn(1, 20),
                repMin = repMin.coerceAtLeast(1),
                repMax = repMax.coerceAtLeast(repMin),
                restSeconds = restSeconds.coerceIn(0, 900),
                incrementKg = incrementKg,
                sync = syncStore.nextMeta(null)
            )
        )
    }

    suspend fun updateRoutineExercise(item: RoutineExerciseEntity) {
        routineExerciseDao.upsert(
            item.copy(
                workingSets = item.workingSets.coerceIn(1, 20),
                repMin = item.repMin.coerceAtLeast(1),
                repMax = item.repMax.coerceAtLeast(item.repMin),
                restSeconds = item.restSeconds.coerceIn(0, 900),
                sync = syncStore.nextMeta(item.sync)
            )
        )
    }

    suspend fun removeRoutineExercise(item: RoutineExerciseEntity) {
        routineExerciseDao.upsert(
            item.copy(sync = syncStore.nextMeta(item.sync, deleted = true))
        )
    }

    suspend fun moveRoutineExercise(item: RoutineExerciseEntity, delta: Int) {
        val items = routineExerciseDao.getForRoutine(item.routineId).toMutableList()
        val index = items.indexOfFirst { it.id == item.id }
        if (index < 0) return
        val target = index + delta
        if (target !in items.indices) return
        val moved = items.removeAt(index)
        items.add(target, moved)
        items.forEachIndexed { position, entity ->
            if (entity.position != position) {
                routineExerciseDao.upsert(
                    entity.copy(position = position, sync = syncStore.nextMeta(entity.sync))
                )
            }
        }
    }

    // ---------------------------------------------------------------- sessions

    fun observeInProgressSession(): Flow<SessionEntity?> = sessionDao.observeInProgress()

    fun observeRecentSessions(limit: Int = 20): Flow<List<SessionEntity>> =
        sessionDao.observeRecent(limit)

    fun observeFinishedSessions(): Flow<List<SessionEntity>> = sessionDao.observeFinished()

    suspend fun inProgressSession(): SessionEntity? = sessionDao.getInProgress()

    /** Starts a workout from a routine, snapshotting its exercises into the session. */
    suspend fun startSessionFromRoutine(routineId: String): String {
        val routine = routineDao.getById(routineId) ?: error("Routine not found")
        val items = routineExerciseDao.getForRoutine(routineId)
        val exercises = exerciseDao.getActive().associateBy { it.id }
        val prefs = prefs()
        val sessionId = "session:${UUID.randomUUID()}"
        val now = clock()

        sessionDao.upsert(
            SessionEntity(
                id = sessionId,
                routineId = routineId,
                routineName = routine.name,
                startedAt = now,
                finishedAt = null,
                sync = syncStore.nextMeta(null)
            )
        )

        items.forEachIndexed { index, item ->
            val exercise = exercises[item.exerciseId]
            val sessionExerciseId = "sex:${UUID.randomUUID()}"
            sessionExerciseDao.upsert(
                SessionExerciseEntity(
                    id = sessionExerciseId,
                    sessionId = sessionId,
                    exerciseId = item.exerciseId,
                    exerciseName = exercise?.name ?: "Unknown exercise",
                    primaryMuscle = exercise?.primaryMuscle ?: MuscleGroup.FULL_BODY.name,
                    isBodyweight = exercise?.isBodyweight ?: false,
                    position = index,
                    plannedSets = item.workingSets,
                    repMin = item.repMin,
                    repMax = item.repMax,
                    restSeconds = item.restSeconds,
                    incrementKg = item.incrementKg,
                    skipped = false,
                    sync = syncStore.nextMeta(null)
                )
            )
            repeat(item.workingSets) { setIndex ->
                setDao.upsert(
                    SetEntity(
                        id = "set:${UUID.randomUUID()}",
                        sessionId = sessionId,
                        sessionExerciseId = sessionExerciseId,
                        exerciseId = item.exerciseId,
                        position = setIndex,
                        type = SetType.WORKING.name,
                        weightKg = 0.0,
                        reps = 0,
                        rir = null,
                        completed = false,
                        completedAt = null,
                        sync = syncStore.nextMeta(null)
                    )
                )
            }
        }
        return sessionId
    }

    /**
     * Starts a standalone session for one exercise with a single empty working round.
     *
     * Every exercise is logged on its own, so the session snapshots only this exercise and
     * its own name becomes the session title.
     */
    suspend fun startExerciseSession(exerciseId: String): String {
        val exercise = exerciseDao.getById(exerciseId) ?: error("Exercise not found: $exerciseId")
        val prefs = prefs()
        val sessionId = "session:${UUID.randomUUID()}"
        val sessionExerciseId = "sex:${UUID.randomUUID()}"
        sessionDao.upsert(
            SessionEntity(
                id = sessionId,
                routineId = null,
                routineName = exercise.name,
                startedAt = clock(),
                finishedAt = null,
                sync = syncStore.nextMeta(null)
            )
        )
        sessionExerciseDao.upsert(
            SessionExerciseEntity(
                id = sessionExerciseId,
                sessionId = sessionId,
                exerciseId = exercise.id,
                exerciseName = exercise.name,
                primaryMuscle = exercise.primaryMuscle,
                isBodyweight = exercise.isBodyweight,
                position = 0,
                plannedSets = 3,
                repMin = 8,
                repMax = 12,
                restSeconds = prefs.defaultRestSeconds,
                incrementKg = prefs.defaultIncrementKg,
                skipped = false,
                sync = syncStore.nextMeta(null)
            )
        )
        setDao.upsert(
            SetEntity(
                id = "set:${UUID.randomUUID()}",
                sessionId = sessionId,
                sessionExerciseId = sessionExerciseId,
                exerciseId = exercise.id,
                position = 0,
                type = SetType.WORKING.name,
                weightKg = 0.0,
                reps = 0,
                rir = null,
                completed = false,
                completedAt = null,
                sync = syncStore.nextMeta(null)
            )
        )
        return sessionId
    }

    /**
     * Starts an empty workout the user fills in as they go.
     */
    suspend fun startEmptySession(name: String = "Freestyle session"): String {
        val sessionId = "session:${UUID.randomUUID()}"
        sessionDao.upsert(
            SessionEntity(
                id = sessionId,
                routineId = null,
                routineName = name,
                startedAt = clock(),
                finishedAt = null,
                sync = syncStore.nextMeta(null)
            )
        )
        return sessionId
    }

    /**
     * Adds an exercise to the running session. This affects only this session; the routine is
     * left untouched unless the user explicitly asks to update it.
     */
    suspend fun addExerciseToSession(sessionId: String, exerciseId: String) {
        val exercise = exerciseDao.getById(exerciseId) ?: return
        val existing = sessionExerciseDao.getForSession(sessionId)
        val prefs = prefs()
        val sessionExerciseId = "sex:${UUID.randomUUID()}"
        sessionExerciseDao.upsert(
            SessionExerciseEntity(
                id = sessionExerciseId,
                sessionId = sessionId,
                exerciseId = exerciseId,
                exerciseName = exercise.name,
                primaryMuscle = exercise.primaryMuscle,
                isBodyweight = exercise.isBodyweight,
                position = existing.size,
                plannedSets = 3,
                repMin = 8,
                repMax = 12,
                restSeconds = prefs.defaultRestSeconds,
                incrementKg = prefs.defaultIncrementKg,
                skipped = false,
                sync = syncStore.nextMeta(null)
            )
        )
        repeat(3) { setIndex ->
            setDao.upsert(
                SetEntity(
                    id = "set:${UUID.randomUUID()}",
                    sessionId = sessionId,
                    sessionExerciseId = sessionExerciseId,
                    exerciseId = exerciseId,
                    position = setIndex,
                    type = SetType.WORKING.name,
                    weightKg = 0.0,
                    reps = 0,
                    rir = null,
                    completed = false,
                    completedAt = null,
                    sync = syncStore.nextMeta(null)
                )
            )
        }
    }

    suspend fun setExerciseSkipped(sessionExerciseId: String, skipped: Boolean) {
        val entity = sessionExerciseDao.getById(sessionExerciseId) ?: return
        sessionExerciseDao.upsert(
            entity.copy(skipped = skipped, sync = syncStore.nextMeta(entity.sync))
        )
    }

    suspend fun removeExerciseFromSession(sessionExerciseId: String) {
        val entity = sessionExerciseDao.getById(sessionExerciseId) ?: return
        sessionExerciseDao.upsert(
            entity.copy(sync = syncStore.nextMeta(entity.sync, deleted = true))
        )
        setDao.getForSessionExercise(sessionExerciseId).forEach { set ->
            setDao.upsert(set.copy(sync = syncStore.nextMeta(set.sync, deleted = true)))
        }
    }

    suspend fun updateSessionExerciseTargets(
        sessionExerciseId: String,
        plannedSets: Int? = null,
        repMin: Int? = null,
        repMax: Int? = null,
        restSeconds: Int? = null,
        incrementKg: Double? = null
    ) {
        val entity = sessionExerciseDao.getById(sessionExerciseId) ?: return
        sessionExerciseDao.upsert(
            entity.copy(
                plannedSets = plannedSets ?: entity.plannedSets,
                repMin = repMin ?: entity.repMin,
                repMax = repMax ?: entity.repMax,
                restSeconds = restSeconds ?: entity.restSeconds,
                incrementKg = incrementKg ?: entity.incrementKg,
                sync = syncStore.nextMeta(entity.sync)
            )
        )
    }

    // ---------------------------------------------------------------- sets

    suspend fun addSet(sessionExerciseId: String, type: SetType) {
        val sessionExercise = sessionExerciseDao.getById(sessionExerciseId) ?: return
        val existing = setDao.getForSessionExercise(sessionExerciseId)
        val position = (existing.maxOfOrNull { it.position } ?: -1) + 1
        setDao.upsert(
            SetEntity(
                id = "set:${UUID.randomUUID()}",
                sessionId = sessionExercise.sessionId,
                sessionExerciseId = sessionExerciseId,
                exerciseId = sessionExercise.exerciseId,
                position = position,
                type = type.name,
                weightKg = 0.0,
                reps = 0,
                rir = null,
                completed = false,
                completedAt = null,
                sync = syncStore.nextMeta(null)
            )
        )
    }

    suspend fun deleteSet(set: SetEntity) {
        setDao.upsert(set.copy(sync = syncStore.nextMeta(set.sync, deleted = true)))
    }

    suspend fun updateSetValues(setId: String, weightKg: Double, reps: Int, rir: Int?) {
        val set = setDao.getById(setId) ?: return
        setDao.upsert(
            set.copy(
                weightKg = weightKg,
                reps = reps,
                rir = rir,
                sync = syncStore.nextMeta(set.sync)
            )
        )
    }

    suspend fun updateSetWeight(setId: String, weightKg: Double) {
        val set = setDao.getById(setId) ?: return
        setDao.upsert(set.copy(weightKg = weightKg, sync = syncStore.nextMeta(set.sync)))
    }

    suspend fun updateSetReps(setId: String, reps: Int) {
        val set = setDao.getById(setId) ?: return
        setDao.upsert(set.copy(reps = reps, sync = syncStore.nextMeta(set.sync)))
    }

    suspend fun updateSetRir(setId: String, rir: Int?) {
        val set = setDao.getById(setId) ?: return
        setDao.upsert(set.copy(rir = rir, sync = syncStore.nextMeta(set.sync)))
    }

    suspend fun deleteSetById(setId: String) {
        setDao.getById(setId)?.let { deleteSet(it) }
    }

    /** One-shot read used by the workout screen. */
    suspend fun observeInProgressSessionOnce(sessionId: String): SessionEntity? =
        sessionDao.getById(sessionId)

    suspend fun sessionExercises(sessionId: String): List<SessionExerciseEntity> =
        sessionExerciseDao.getForSession(sessionId)

    suspend fun sessionSets(sessionId: String): List<SetEntity> =
        setDao.getForSession(sessionId)

    /** Most recent finished session for an exercise, excluding the running one. */
    suspend fun lastFinishedSnapshot(
        exerciseId: String,
        excludeSessionId: String
    ): ExerciseSessionSnapshot? = exerciseHistory()
        .firstOrNull { it.exerciseId == exerciseId && it.sessionId != excludeSessionId && !it.skipped }

    /**
     * Writes a progression cue back to the routine. Only called when the user explicitly
     * chooses to update the routine rather than just this session.
     */
    suspend fun applyCueToRoutine(
        sessionId: String,
        sessionExerciseId: String,
        cue: com.ironlog.app.domain.ProgressionCue
    ) {
        val sessionExercise = sessionExerciseDao.getById(sessionExerciseId) ?: return
        val session = sessionDao.getById(sessionId) ?: return
        val routineId = session.routineId ?: return
        val match = routineExerciseDao.getForRoutine(routineId)
            .firstOrNull { it.exerciseId == sessionExercise.exerciseId }
            ?: return

        when (cue) {
            is com.ironlog.app.domain.ProgressionCue.AimForAnotherRep -> {
                // Raise the lower bound so the next session aims at the rep that fell short.
                routineExerciseDao.upsert(
                    match.copy(
                        repMin = cue.targetReps.coerceAtMost(match.repMax),
                        sync = syncStore.nextMeta(match.sync)
                    )
                )
            }

            is com.ironlog.app.domain.ProgressionCue.IncreaseWeight -> {
                // Record the heavier target as the new programmed increment baseline by
                // keeping the range and letting the session pre-fill the new weight.
                routineExerciseDao.upsert(
                    match.copy(sync = syncStore.nextMeta(match.sync))
                )
            }
        }
    }

    /**
     * Completes a set and, for working sets, starts the exercise's rest timer.
     * Returns the rest timer end time, or null when no timer was started.
     */
    suspend fun completeSet(setId: String): Long? {
        val set = setDao.getById(setId) ?: return null
        val now = clock()
        setDao.upsert(
            set.copy(
                completed = true,
                completedAt = now,
                sync = syncStore.nextMeta(set.sync)
            )
        )
        if (set.type != SetType.WORKING.name) return null

        val sessionExercise = sessionExerciseDao.getById(set.sessionExerciseId)
        val session = sessionDao.getById(set.sessionId) ?: return null
        val restSeconds = sessionExercise?.restSeconds ?: 0
        if (restSeconds <= 0) return null
        val endsAt = now + restSeconds * 1000L
        sessionDao.upsert(
            session.copy(
                restEndsAt = endsAt,
                restTotalSeconds = restSeconds,
                restExerciseName = sessionExercise?.exerciseName,
                sync = syncStore.nextMeta(session.sync)
            )
        )
        return endsAt
    }

    /** Undoes an accidental completion. Also clears the rest timer it started. */
    suspend fun uncompleteSet(setId: String) {
        val set = setDao.getById(setId) ?: return
        setDao.upsert(
            set.copy(
                completed = false,
                completedAt = null,
                sync = syncStore.nextMeta(set.sync)
            )
        )
        val session = sessionDao.getById(set.sessionId)
        if (session?.restEndsAt != null) {
            sessionDao.upsert(
                session.copy(
                    restEndsAt = null,
                    restTotalSeconds = 0,
                    restExerciseName = null,
                    sync = syncStore.nextMeta(session.sync)
                )
            )
        }
    }

    /** Copies a previous result into today's set. */
    suspend fun copyPreviousIntoSet(setId: String, previous: SetSnapshot) {
        updateSetValues(setId, previous.weightKg, previous.reps, previous.rir)
    }

    // ---------------------------------------------------------------- rest timer

    suspend fun addRestSeconds(sessionId: String, seconds: Int) {
        val session = sessionDao.getById(sessionId) ?: return
        val current = session.restEndsAt ?: return
        sessionDao.upsert(
            session.copy(
                restEndsAt = current + seconds * 1000L,
                restTotalSeconds = session.restTotalSeconds + seconds,
                sync = syncStore.nextMeta(session.sync)
            )
        )
    }

    suspend fun skipRest(sessionId: String) {
        val session = sessionDao.getById(sessionId) ?: return
        sessionDao.upsert(
            session.copy(
                restEndsAt = null,
                restTotalSeconds = 0,
                restExerciseName = null,
                sync = syncStore.nextMeta(session.sync)
            )
        )
    }

    suspend fun startRest(sessionId: String, seconds: Int, exerciseName: String?) {
        val session = sessionDao.getById(sessionId) ?: return
        sessionDao.upsert(
            session.copy(
                restEndsAt = clock() + seconds * 1000L,
                restTotalSeconds = seconds,
                restExerciseName = exerciseName,
                sync = syncStore.nextMeta(session.sync)
            )
        )
    }

    // ---------------------------------------------------------------- finishing

    suspend fun finishSession(sessionId: String) {
        val session = sessionDao.getById(sessionId) ?: return
        sessionDao.upsert(
            session.copy(
                finishedAt = clock(),
                restEndsAt = null,
                restTotalSeconds = 0,
                restExerciseName = null,
                sync = syncStore.nextMeta(session.sync)
            )
        )
    }

    /**
     * Finishes the exercise from the Done button.
     *
     * Every working round with reps entered is marked completed (so rounds typed without
     * tapping the per-round check are still recorded), empty rounds are left out, and the
     * session is closed. Returns false when no round has any reps, so an untouched exercise
     * is never written into history.
     */
    suspend fun finishExerciseSession(sessionId: String): Boolean {
        val session = sessionDao.getById(sessionId) ?: return false
        if (session.finishedAt != null) return false
        val entered = setDao.getForSession(sessionId)
            .filter { SetType.fromName(it.type) == SetType.WORKING && it.reps > 0 }
        if (entered.isEmpty()) return false
        val now = clock()
        entered.forEach { set ->
            if (!set.completed) {
                setDao.upsert(
                    set.copy(
                        completed = true,
                        completedAt = now,
                        sync = syncStore.nextMeta(set.sync)
                    )
                )
            }
        }
        sessionDao.upsert(
            session.copy(
                finishedAt = now,
                restEndsAt = null,
                restTotalSeconds = 0,
                restExerciseName = null,
                sync = syncStore.nextMeta(session.sync)
            )
        )
        return true
    }

    suspend fun discardSession(sessionId: String) {
        val session = sessionDao.getById(sessionId) ?: return
        sessionDao.upsert(
            session.copy(
                finishedAt = clock(),
                restEndsAt = null,
                sync = syncStore.nextMeta(session.sync, deleted = true)
            )
        )
    }

    /**
     * Deletes one logged entry from Progress (from its long-press menu).
     *
     * Everything is soft-deleted with sync tombstones — session, session exercises and sets —
     * so the intentional deletion propagates to Drive and is never resurrected by a merge.
     */
    suspend fun deleteFinishedEntry(sessionId: String) {
        db.withTransaction {
            val session = sessionDao.getById(sessionId) ?: return@withTransaction
            sessionDao.upsert(
                session.copy(
                    restEndsAt = null,
                    restTotalSeconds = 0,
                    restExerciseName = null,
                    sync = syncStore.nextMeta(session.sync, deleted = true)
                )
            )
            sessionExerciseDao.getForSession(sessionId).forEach { se ->
                sessionExerciseDao.upsert(
                    se.copy(sync = syncStore.nextMeta(se.sync, deleted = true))
                )
            }
            setDao.getForSession(sessionId).forEach { set ->
                setDao.upsert(set.copy(sync = syncStore.nextMeta(set.sync, deleted = true)))
            }
        }
    }

    /**
     * Saves edits made to an already-finished entry from the Edit page.
     *
     * Rounds with reps entered are marked completed and re-indexed contiguously; rounds left
     * with zero reps are removed with tombstones. The original [SessionEntity.startedAt] and
     * [SessionEntity.finishedAt] are kept so the entry stays on its original date and never
     * turns into an in-progress workout. Returns false when no round has any reps.
     */
    suspend fun saveEditedSession(sessionId: String): Boolean = db.withTransaction {
        val session = sessionDao.getById(sessionId) ?: return@withTransaction false
        val workingSets = setDao.getForSession(sessionId)
            .filter { SetType.fromName(it.type) == SetType.WORKING }
        val entered = workingSets.filter { it.reps > 0 }.sortedBy { it.position }
        if (entered.isEmpty()) return@withTransaction false

        val now = clock()
        workingSets.filter { it.reps <= 0 }.forEach { set ->
            setDao.upsert(
                set.copy(
                    completed = false,
                    completedAt = null,
                    sync = syncStore.nextMeta(set.sync, deleted = true)
                )
            )
        }
        entered.forEachIndexed { index, set ->
            setDao.upsert(
                set.copy(
                    position = index,
                    completed = true,
                    completedAt = set.completedAt ?: now,
                    sync = syncStore.nextMeta(set.sync)
                )
            )
        }
        sessionDao.upsert(
            session.copy(
                restEndsAt = null,
                restTotalSeconds = 0,
                restExerciseName = null,
                sync = syncStore.nextMeta(session.sync)
            )
        )
        true
    }

    /**
     * Restores the snapshot taken when an already-finished entry was opened for editing.
     * Used when the user closes the Edit page without saving: typed-but-unsaved values are
     * rolled back, newly added rounds are tombstoned and removed rounds are brought back.
     */
    suspend fun restoreSessionSnapshot(
        sessionId: String,
        originalSession: SessionEntity,
        originalSets: List<SetEntity>
    ) {
        db.withTransaction {
            val originalIds = originalSets.map { it.id }.toSet()
            setDao.getForSession(sessionId)
                .filter { it.id !in originalIds }
                .forEach { added ->
                    setDao.upsert(
                        added.copy(sync = syncStore.nextMeta(added.sync, deleted = true))
                    )
                }
            originalSets.forEach { original ->
                val latestMeta = setDao.getById(original.id)?.sync ?: original.sync
                setDao.upsert(
                    original.copy(
                        sync = syncStore.nextMeta(latestMeta, deleted = false)
                    )
                )
            }
            val currentSession = sessionDao.getById(sessionId)
            val baseMeta = currentSession?.sync ?: originalSession.sync
            sessionDao.upsert(
                originalSession.copy(
                    sync = syncStore.nextMeta(baseMeta, deleted = false)
                )
            )
        }
    }

    /**
     * Copies the session's exercise list back into the routine. Only called when the user
     * explicitly chooses to update the routine.
     */
    suspend fun updateRoutineFromSession(sessionId: String) {
        val session = sessionDao.getById(sessionId) ?: return
        val routineId = session.routineId ?: return
        val sessionExercises = sessionExerciseDao.getForSession(sessionId)
        val existing = routineExerciseDao.getForRoutine(routineId)
        val keepIds = sessionExercises.map { it.exerciseId }.toSet()

        existing.filter { it.exerciseId !in keepIds }.forEach { item ->
            routineExerciseDao.upsert(
                item.copy(sync = syncStore.nextMeta(item.sync, deleted = true))
            )
        }

        sessionExercises.forEachIndexed { index, sessionExercise ->
            val match = existing.firstOrNull { it.exerciseId == sessionExercise.exerciseId }
            if (match == null) {
                routineExerciseDao.upsert(
                    RoutineExerciseEntity(
                        id = "rex:${UUID.randomUUID()}",
                        routineId = routineId,
                        exerciseId = sessionExercise.exerciseId,
                        position = index,
                        workingSets = sessionExercise.plannedSets,
                        repMin = sessionExercise.repMin,
                        repMax = sessionExercise.repMax,
                        restSeconds = sessionExercise.restSeconds,
                        incrementKg = sessionExercise.incrementKg,
                        sync = syncStore.nextMeta(null)
                    )
                )
            } else {
                routineExerciseDao.upsert(
                    match.copy(
                        position = index,
                        workingSets = sessionExercise.plannedSets,
                        repMin = sessionExercise.repMin,
                        repMax = sessionExercise.repMax,
                        restSeconds = sessionExercise.restSeconds,
                        incrementKg = sessionExercise.incrementKg,
                        sync = syncStore.nextMeta(match.sync)
                    )
                )
            }
        }
    }

    // ---------------------------------------------------------------- history

    /** All finished sessions as per-exercise snapshots, newest first. */
    suspend fun exerciseHistory(): List<ExerciseSessionSnapshot> {
        val sessions = sessionDao.getFinished().associateBy { it.id }
        if (sessions.isEmpty()) return emptyList()
        val sessionExercises = sessionExerciseDao.getAllActive().filter { it.sessionId in sessions }
        val sets = setDao.getAllActive().groupBy { it.sessionExerciseId }

        return sessionExercises.mapNotNull { se ->
            val session = sessions[se.sessionId] ?: return@mapNotNull null
            val setEntities = sets[se.id].orEmpty()
            ExerciseSessionSnapshot(
                sessionId = session.id,
                sessionStartedAt = session.startedAt,
                exerciseId = se.exerciseId,
                exerciseName = se.exerciseName,
                muscle = MuscleGroup.fromName(se.primaryMuscle),
                skipped = se.skipped,
                sets = setEntities.map { set ->
                    SetSnapshot(
                        id = set.id,
                        position = set.position,
                        type = SetType.fromName(set.type),
                        weightKg = set.weightKg,
                        reps = set.reps,
                        rir = set.rir,
                        completed = set.completed
                    )
                }
            )
        }.sortedByDescending { it.sessionStartedAt }
    }

    suspend fun historyForExercise(exerciseId: String): List<ExerciseSessionSnapshot> =
        exerciseHistory().filter { it.exerciseId == exerciseId }

    /**
     * The previous finished session's results for an exercise, excluding [currentSessionId].
     * Rows line up by position so each of today's sets shows its own previous result.
     */
    suspend fun previousResults(exerciseId: String, currentSessionId: String): PreviousResults? {
        val candidates = exerciseHistory()
            .filter { it.exerciseId == exerciseId && it.sessionId != currentSessionId && !it.skipped }
        val last = candidates.firstOrNull { it.sets.any { set -> set.completed } } ?: return null
        val completed = last.sets.filter { it.completed }.sortedBy { it.position }
        return PreviousResults(
            sessionId = last.sessionId,
            sessionStartedAt = last.sessionStartedAt,
            warmups = completed.filter { it.type == SetType.WARMUP },
            working = completed.filter { it.type == SetType.WORKING }
        )
    }

    // ---------------------------------------------------------------- profile

    /**
     * Lifetime training totals for the profile page.
     *
     * Built from finished sessions only, so an abandoned in-progress workout never inflates
     * the numbers. In-progress sessions are reported separately via [observeInProgressSession].
     */
    suspend fun profileSummary(): ProfileSummary {
        val finishedIds = sessionDao.getFinished().map { it.id }.toSet()
        if (finishedIds.isEmpty()) return ProfileSummary.EMPTY
        return ProfileSummary.from(
            snapshots = exerciseHistory(),
            distinctSessionIds = finishedIds
        )
    }

    // ---------------------------------------------------------------- conflicts

    fun observeUnresolvedConflicts(): Flow<List<ConflictEntity>> = conflictDao.observeUnresolved()

    suspend fun unresolvedConflicts(): List<ConflictEntity> = conflictDao.getUnresolved()

    /**
     * Resolves a conflict by keeping one version. The chosen version is written as a new
     * revision descending from the highest revision either side had, so both devices converge.
     */
    suspend fun resolveConflict(conflictId: String, keepDeviceId: String) {
        val conflict = conflictDao.getById(conflictId) ?: return
        val payload = SyncJson.json.decodeFromString(ConflictPayload.serializer(), conflict.payloadJson)
        val chosen = payload.versionFor(keepDeviceId) ?: payload.versions.firstOrNull() ?: return
        val highestRev = payload.versions.maxOf { version ->
            version.revId.substringAfterLast(':').toLongOrNull() ?: 0L
        }
        val newRev = highestRev + 1L
        val now = clock()
        val record = SyncRecord(
            id = conflict.recordId,
            rev = newRev,
            revId = SyncRecord.revIdOf(deviceId, newRev),
            updatedAt = now,
            deleted = chosen.deleted,
            deviceId = deviceId,
            payload = chosen.payload
        )
        // Base is the revision we are superseding, so the other device sees a clean descendant.
        val baseRevId = payload.versions
            .firstOrNull { it.deviceId != keepDeviceId }
            ?.revId
            ?: chosen.revId
        applyResolvedRecord(conflict.collection, record, baseRevId)

        conflictDao.upsert(
            conflict.copy(
                resolved = true,
                sync = syncStore.nextMeta(conflict.sync, deleted = true)
            )
        )
    }

    private suspend fun applyResolvedRecord(
        collection: String,
        record: SyncRecord,
        baseRevId: String
    ) {
        when (collection) {
            SyncCollections.EXERCISES -> {
                val existing = exerciseDao.getById(record.id)
                exerciseDao.upsert(
                    SyncCodec.decodeExercise(record, baseRevId).copy(
                        sync = SyncCodec.decodeExercise(record, baseRevId).sync.copy(
                            syncedRevId = baseRevId
                        )
                    )
                )
                if (existing == null) return
            }

            SyncCollections.ROUTINES -> routineDao.upsert(SyncCodec.decodeRoutine(record, baseRevId))

            SyncCollections.ROUTINE_EXERCISES ->
                routineExerciseDao.upsert(SyncCodec.decodeRoutineExercise(record, baseRevId))

            SyncCollections.SESSIONS -> sessionDao.upsert(SyncCodec.decodeSession(record, baseRevId))

            SyncCollections.SESSION_EXERCISES ->
                sessionExerciseDao.upsert(SyncCodec.decodeSessionExercise(record, baseRevId))

            SyncCollections.SETS -> setDao.upsert(SyncCodec.decodeSet(record, baseRevId))

            SyncCollections.PREFS -> {
                val existing = prefsDao.get()
                val decoded = SyncCodec.decodePrefs(record, baseRevId)
                prefsDao.upsert(
                    decoded.copy(
                        syncEnabled = existing?.syncEnabled ?: false,
                        accountEmail = existing?.accountEmail,
                        lastSyncAt = existing?.lastSyncAt,
                        lastSyncStatus = existing?.lastSyncStatus ?: "NEVER",
                        lastSyncMessage = existing?.lastSyncMessage ?: ""
                    )
                )
            }
        }
    }

    // ---------------------------------------------------------------- backup

    /** Full local snapshot used by manual export. */
    suspend fun exportBackup(): BackupFile {
        return BackupFile(
            exportedAt = clock(),
            deviceId = deviceId,
            exercises = exerciseDao.getAllIncludingDeleted(),
            routines = routineDao.getAllIncludingDeleted(),
            routineExercises = routineExerciseDao.getAllIncludingDeleted(),
            sessions = sessionDao.getAllIncludingDeleted(),
            sessionExercises = sessionExerciseDao.getAllIncludingDeleted(),
            sets = setDao.getAllIncludingDeleted(),
            prefs = prefs()
        )
    }

    /**
     * Restores a backup. Existing rows with the same id are replaced only when the backup's
     * revision is at least as new, so importing an old file cannot silently roll data back.
     */
    suspend fun importBackup(backup: BackupFile): Int {
        var imported = 0

        fun newerOrEqual(incoming: SyncMeta, existing: SyncMeta?): Boolean =
            existing == null || incoming.rev >= existing.rev

        backup.exercises.forEach { entity ->
            val existing = exerciseDao.getById(entity.id)
            if (newerOrEqual(entity.sync, existing?.sync)) {
                exerciseDao.upsert(entity)
                imported++
            }
        }
        backup.routines.forEach { entity ->
            val existing = routineDao.getById(entity.id)
            if (newerOrEqual(entity.sync, existing?.sync)) {
                routineDao.upsert(entity)
                imported++
            }
        }
        backup.routineExercises.forEach { entity ->
            val existing = routineExerciseDao.getById(entity.id)
            if (newerOrEqual(entity.sync, existing?.sync)) {
                routineExerciseDao.upsert(entity)
                imported++
            }
        }
        backup.sessions.forEach { entity ->
            val existing = sessionDao.getById(entity.id)
            if (newerOrEqual(entity.sync, existing?.sync)) {
                sessionDao.upsert(entity)
                imported++
            }
        }
        backup.sessionExercises.forEach { entity ->
            val existing = sessionExerciseDao.getById(entity.id)
            if (newerOrEqual(entity.sync, existing?.sync)) {
                sessionExerciseDao.upsert(entity)
                imported++
            }
        }
        backup.sets.forEach { entity ->
            val existing = setDao.getById(entity.id)
            if (newerOrEqual(entity.sync, existing?.sync)) {
                setDao.upsert(entity)
                imported++
            }
        }
        backup.prefs?.let { incoming ->
            val existing = prefsDao.get()
            if (newerOrEqual(incoming.sync, existing?.sync)) {
                prefsDao.upsert(
                    incoming.copy(
                        syncEnabled = existing?.syncEnabled ?: false,
                        accountEmail = existing?.accountEmail,
                        lastSyncAt = existing?.lastSyncAt,
                        lastSyncStatus = existing?.lastSyncStatus ?: "NEVER",
                        lastSyncMessage = existing?.lastSyncMessage ?: ""
                    )
                )
                imported++
            }
        }
        return imported
    }

    // ---------------------------------------------------------------- diagnostics

    suspend fun counts(): Map<String, Int> = mapOf(
        "exercises" to exerciseDao.countActive(),
        "routines" to routineDao.countActive(),
        "sessions" to sessionDao.countActive(),
        "sets" to setDao.countActive()
    )
}
