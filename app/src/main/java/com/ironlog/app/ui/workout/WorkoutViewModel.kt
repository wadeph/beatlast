package com.ironlog.app.ui.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ironlog.app.data.WorkoutRepository
import com.ironlog.app.data.db.SessionEntity
import com.ironlog.app.data.db.SessionExerciseEntity
import com.ironlog.app.data.db.SetEntity
import com.ironlog.app.domain.MuscleGroup
import com.ironlog.app.domain.PreviousResults
import com.ironlog.app.domain.Progression
import com.ironlog.app.domain.ProgressionCue
import com.ironlog.app.domain.SetSnapshot
import com.ironlog.app.domain.SetType
import com.ironlog.app.domain.Units
import com.ironlog.app.domain.WeightUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One round in the reps page: today's set plus the previous session's result. */
data class SetRow(
    val set: SetEntity,
    val previous: SetSnapshot?,
    val indexWithinType: Int
)

data class ExerciseBlock(
    val sessionExercise: SessionExerciseEntity,
    val rows: List<SetRow>,
    val previous: PreviousResults?,
    val cue: ProgressionCue?,
    val cueDismissed: Boolean
)

data class WorkoutUiState(
    val session: SessionEntity? = null,
    val blocks: List<ExerciseBlock> = emptyList(),
    val unit: WeightUnit = WeightUnit.KG,
    val restRemainingMillis: Long = 0L,
    val restTotalSeconds: Int = 0,
    val restExerciseName: String? = null,
    val lastCompletedSetId: String? = null,
    val message: String? = null,
    val loading: Boolean = true,
    /** True when opened from Progress -> long-press -> Edit on an already finished entry. */
    val isEditingFinished: Boolean = false
) {
    val exerciseName: String
        get() = blocks.firstOrNull()?.sessionExercise?.exerciseName
            ?: session?.routineName
            ?: "Exercise"

    val muscleLabel: String
        get() = blocks.firstOrNull()?.sessionExercise?.primaryMuscle
            ?.let { MuscleGroup.fromName(it).label }
            ?: ""
}

/**
 * Backs the reps page for one exercise.
 *
 * Every input is written to Room as it is typed, so leaving the page, locking the phone or
 * killing the app never loses a round. "Done" closes the exercise and records every round
 * that has reps entered.
 */
class WorkoutViewModel(
    private val repository: WorkoutRepository,
    private val sessionId: String
) : ViewModel() {

    private val _state = MutableStateFlow(WorkoutUiState())
    val state: StateFlow<WorkoutUiState> = _state.asStateFlow()

    private val dismissedCues = MutableStateFlow<Set<String>>(emptySet())

    // Serialises keystroke writes with Save/Cancel so a save can never read pre-keystroke values.
    private val writeMutex = Mutex()

    // Snapshot taken once when opening an already finished entry; restored if cancelled.
    private var originalSessionSnapshot: SessionEntity? = null
    private var originalSetsSnapshot: List<SetEntity>? = null
    private var closing = false

    init {
        viewModelScope.launch {
            combine(
                repository.observePrefs(),
                repository.observeInProgressSession()
            ) { prefs, _ -> prefs }
                .collect { prefs ->
                    _state.value = _state.value.copy(
                        unit = WeightUnit.fromName(prefs.unit)
                    )
                }
        }
        viewModelScope.launch { refresh() }
    }

    private suspend fun refresh() {
        val session = repository.observeInProgressSessionOnce(sessionId)
        if (session == null) {
            _state.value = _state.value.copy(session = null, loading = false)
            return
        }
        val isEditingFinished = session.finishedAt != null
        if (isEditingFinished && originalSetsSnapshot == null) {
            originalSessionSnapshot = session
            originalSetsSnapshot = repository.sessionSets(sessionId)
        }
        val sessionExercises = repository.sessionExercises(sessionId)
        val allSets = repository.sessionSets(sessionId)
        val prefs = repository.prefs()
        val unit = WeightUnit.fromName(prefs.unit)

        val blocks = sessionExercises.map { se ->
            val sets = allSets.filter { it.sessionExerciseId == se.id }
            val previous = repository.previousResults(se.exerciseId, sessionId)
            val rows = buildRows(sets, previous)
            val lastSession = repository.lastFinishedSnapshot(se.exerciseId, sessionId)
            val cue = if (prefs.progressionCueEnabled && !se.skipped && !isEditingFinished) {
                // Without a routine the most recent session defines the working set count,
                // while the rep range (8-12) and increment come from the exercise defaults.
                Progression.evaluate(
                    programmedSets = lastSession?.workingSets?.size ?: se.plannedSets,
                    repMin = se.repMin,
                    repMax = se.repMax,
                    incrementKg = prefs.defaultIncrementKg,
                    lastSession = lastSession
                )
            } else {
                null
            }
            ExerciseBlock(
                sessionExercise = se,
                rows = rows,
                previous = previous,
                cue = cue,
                cueDismissed = dismissedCues.value.contains(se.id)
            )
        }

        _state.value = _state.value.copy(
            session = session,
            blocks = blocks,
            unit = unit,
            loading = false,
            isEditingFinished = isEditingFinished
        )
        updateRest(session)
    }

    /**
     * Builds rows in display order and lines each round up with the previous session's
     * result at the same position, so 10/9/8 from last time land on Round 1/2/3.
     */
    private fun buildRows(sets: List<SetEntity>, previous: PreviousResults?): List<SetRow> {
        val ordered = sets
            .filter { it.type != SetType.WARMUP.name }
            .sortedBy { it.position }
        return ordered.mapIndexed { index, set ->
            SetRow(set = set, previous = previous?.forRow(SetType.WORKING, index), indexWithinType = index)
        }
    }

    private fun updateRest(session: SessionEntity) {
        val endsAt = session.restEndsAt
        val remaining = if (endsAt == null) 0L else (endsAt - System.currentTimeMillis()).coerceAtLeast(0L)
        _state.value = _state.value.copy(
            restRemainingMillis = remaining,
            restTotalSeconds = session.restTotalSeconds,
            restExerciseName = session.restExerciseName
        )
    }

    /** Recomputes the countdown from the persisted end time, so it is correct after a return. */
    fun tickRest() {
        val session = _state.value.session ?: return
        updateRest(session)
    }

    fun setWeight(setId: String, displayValue: String) {
        val unit = _state.value.unit
        val display = displayValue.toDoubleOrNull() ?: 0.0
        val kg = Units.toKg(display, unit)
        viewModelScope.launch {
            writeMutex.withLock { repository.updateSetWeight(setId, kg) }
        }
    }

    fun setReps(setId: String, reps: String) {
        val value = reps.toIntOrNull() ?: 0
        viewModelScope.launch {
            writeMutex.withLock { repository.updateSetReps(setId, value) }
        }
    }

    /** Copies a previous result into today's round so it can be adjusted before completing. */
    fun copyPrevious(setId: String, previous: SetSnapshot) {
        viewModelScope.launch {
            repository.copyPreviousIntoSet(setId, previous)
            refresh()
        }
    }

    fun completeSet(setId: String) {
        viewModelScope.launch {
            repository.completeSet(setId)
            _state.value = _state.value.copy(lastCompletedSetId = setId)
            refresh()
        }
    }

    fun undoComplete(setId: String) {
        viewModelScope.launch {
            repository.uncompleteSet(setId)
            _state.value = _state.value.copy(lastCompletedSetId = null)
            refresh()
        }
    }

    fun addRound(sessionExerciseId: String) {
        viewModelScope.launch {
            repository.addSet(sessionExerciseId, SetType.WORKING)
            refresh()
        }
    }

    fun deleteRound(setId: String) {
        viewModelScope.launch {
            repository.deleteSetById(setId)
            refresh()
        }
    }

    fun addRestSeconds(seconds: Int = 30) {
        viewModelScope.launch {
            repository.addRestSeconds(sessionId, seconds)
            refresh()
        }
    }

    fun skipRest() {
        viewModelScope.launch {
            repository.skipRest(sessionId)
            refresh()
        }
    }

    fun dismissCue(sessionExerciseId: String) {
        dismissedCues.value = dismissedCues.value + sessionExerciseId
        _state.value = _state.value.copy(
            blocks = _state.value.blocks.map {
                if (it.sessionExercise.id == sessionExerciseId) it.copy(cueDismissed = true) else it
            }
        )
    }

    /**
     * Applies the progression cue only because the user tapped it. A weight increase fills
     * the suggested weight into rounds that are still empty; a rep target updates the
     * session target. Nothing changes unless the user chooses to apply.
     */
    fun applyCue(sessionExerciseId: String, cue: ProgressionCue) {
        viewModelScope.launch {
            when (cue) {
                is ProgressionCue.IncreaseWeight -> {
                    val block = _state.value.blocks
                        .firstOrNull { it.sessionExercise.id == sessionExerciseId }
                    block?.rows
                        ?.filter { !it.set.completed && it.set.reps == 0 }
                        ?.forEach { row ->
                            repository.updateSetWeight(row.set.id, cue.suggestedWeightKg)
                        }
                }

                is ProgressionCue.AimForAnotherRep -> {
                    repository.updateSessionExerciseTargets(
                        sessionExerciseId = sessionExerciseId,
                        repMin = cue.targetReps
                    )
                }
            }
            dismissCue(sessionExerciseId)
            refresh()
        }
    }

    fun finishExercise(onFinished: () -> Unit) {
        viewModelScope.launch {
            val finished = repository.finishExerciseSession(sessionId)
            if (finished) {
                onFinished()
            } else {
                _state.value = _state.value.copy(
                    message = "Enter reps for at least one round before tapping Done."
                )
            }
        }
    }

    fun discard(onDiscarded: () -> Unit) {
        viewModelScope.launch {
            repository.discardSession(sessionId)
            onDiscarded()
        }
    }

    /** Saves edits to an existing finished entry and returns to the Progress detail. */
    fun saveEdited(onSaved: () -> Unit) {
        if (closing) return
        viewModelScope.launch {
            val saved = writeMutex.withLock { repository.saveEditedSession(sessionId) }
            if (saved) {
                closing = true
                onSaved()
            } else {
                _state.value = _state.value.copy(
                    message = "Enter reps for at least one round before saving."
                )
            }
        }
    }

    /**
     * Closes the page via X or Back. On a finished-entry edit this discards unsaved edits
     * back to the opening snapshot; on a new in-progress exercise it leaves logging intact.
     */
    fun close(onClosed: () -> Unit) {
        if (closing) return
        closing = true
        val snapshotSession = originalSessionSnapshot
        val snapshotSets = originalSetsSnapshot
        viewModelScope.launch {
            if (_state.value.isEditingFinished && snapshotSession != null && snapshotSets != null) {
                writeMutex.withLock {
                    repository.restoreSessionSnapshot(sessionId, snapshotSession, snapshotSets)
                }
            }
            onClosed()
        }
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }

    companion object {
        fun factory(repository: WorkoutRepository, sessionId: String) =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    WorkoutViewModel(repository, sessionId) as T
            }
    }
}
