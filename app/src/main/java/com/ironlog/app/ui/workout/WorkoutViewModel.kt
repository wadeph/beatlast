package com.ironlog.app.ui.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ironlog.app.data.WorkoutRepository
import com.ironlog.app.data.db.SessionEntity
import com.ironlog.app.data.db.SessionExerciseEntity
import com.ironlog.app.data.db.SetEntity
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** One row in the workout screen: today's set plus the previous session's result. */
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
    val progressionCueEnabled: Boolean = true,
    val restRemainingMillis: Long = 0L,
    val restTotalSeconds: Int = 0,
    val restExerciseName: String? = null,
    val lastCompletedSetId: String? = null,
    val structureChanged: Boolean = false,
    val loading: Boolean = true
)

class WorkoutViewModel(
    private val repository: WorkoutRepository,
    private val sessionId: String
) : ViewModel() {

    private val _state = MutableStateFlow(WorkoutUiState())
    val state: StateFlow<WorkoutUiState> = _state.asStateFlow()

    private val dismissedCues = MutableStateFlow<Set<String>>(emptySet())
    private var sessionStartedStructure: Set<String>? = null

    init {
        viewModelScope.launch {
            combine(
                repository.observePrefs(),
                repository.observeInProgressSession()
            ) { prefs, _ -> prefs }
                .collect { prefs ->
                    _state.value = _state.value.copy(
                        unit = WeightUnit.fromName(prefs.unit),
                        progressionCueEnabled = prefs.progressionCueEnabled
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
        val sessionExercises = repository.sessionExercises(sessionId)
        val allSets = repository.sessionSets(sessionId)
        val prefs = repository.prefs()
        val unit = WeightUnit.fromName(prefs.unit)

        if (sessionStartedStructure == null) {
            sessionStartedStructure = sessionExercises.map { it.exerciseId }.toSet()
        }
        val changed = sessionStartedStructure != sessionExercises.map { it.exerciseId }.toSet()

        val blocks = sessionExercises.map { se ->
            val sets = allSets.filter { it.sessionExerciseId == se.id }
            val previous = repository.previousResults(se.exerciseId, sessionId)
            val rows = buildRows(sets, previous)
            val cue = if (prefs.progressionCueEnabled && !se.skipped) {
                Progression.evaluate(
                    programmedSets = se.plannedSets,
                    repMin = se.repMin,
                    repMax = se.repMax,
                    incrementKg = se.incrementKg,
                    lastSession = repository.lastFinishedSnapshot(se.exerciseId, sessionId)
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
            progressionCueEnabled = prefs.progressionCueEnabled,
            structureChanged = changed,
            loading = false
        )
        updateRest(session)
    }

    /**
     * Builds rows in display order and lines each row up with the previous session's result
     * at the same position within its type. Warm-ups match warm-ups, working sets match
     * working sets, so 10/9/8 from last time land on rows 1/2/3.
     */
    private fun buildRows(sets: List<SetEntity>, previous: PreviousResults?): List<SetRow> {
        val ordered = sets.sortedWith(
            compareBy({ it.type != SetType.WARMUP.name }, { it.position })
        )
        var warmupIndex = 0
        var workingIndex = 0
        return ordered.map { set ->
            val type = SetType.fromName(set.type)
            val index = when (type) {
                SetType.WARMUP -> warmupIndex++
                SetType.WORKING -> workingIndex++
            }
            SetRow(set = set, previous = previous?.forRow(type, index), indexWithinType = index)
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
            repository.updateSetWeight(setId, kg)
        }
    }

    fun setReps(setId: String, reps: String) {
        val value = reps.toIntOrNull() ?: 0
        viewModelScope.launch { repository.updateSetReps(setId, value) }
    }

    fun setRir(setId: String, rir: String) {
        val value = rir.trim().ifBlank { null }?.toIntOrNull()
        viewModelScope.launch { repository.updateSetRir(setId, value) }
    }

    /** Copies a previous result into today's set so it can be adjusted before completing. */
    fun copyPrevious(setId: String, previous: SetSnapshot) {
        viewModelScope.launch {
            repository.copyPreviousIntoSet(setId, previous)
            refresh()
        }
    }

    fun copyAllPrevious(sessionExerciseId: String) {
        viewModelScope.launch {
            val block = _state.value.blocks.firstOrNull { it.sessionExercise.id == sessionExerciseId }
                ?: return@launch
            block.rows.forEach { row ->
                row.previous?.let { repository.copyPreviousIntoSet(row.set.id, it) }
            }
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

    fun addSet(sessionExerciseId: String, type: SetType) {
        viewModelScope.launch {
            repository.addSet(sessionExerciseId, type)
            refresh()
        }
    }

    fun deleteSet(setId: String) {
        viewModelScope.launch {
            repository.deleteSetById(setId)
            refresh()
        }
    }

    fun addExercise(exerciseId: String) {
        viewModelScope.launch {
            repository.addExerciseToSession(sessionId, exerciseId)
            refresh()
        }
    }

    fun skipExercise(sessionExerciseId: String, skipped: Boolean) {
        viewModelScope.launch {
            repository.setExerciseSkipped(sessionExerciseId, skipped)
            refresh()
        }
    }

    fun removeExercise(sessionExerciseId: String) {
        viewModelScope.launch {
            repository.removeExerciseFromSession(sessionExerciseId)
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
     * Applies the progression cue to this session's targets. The routine is only updated when
     * [updateRoutine] is true, which the UI asks about explicitly.
     */
    fun applyCue(sessionExerciseId: String, cue: ProgressionCue, updateRoutine: Boolean) {
        viewModelScope.launch {
            when (cue) {
                is ProgressionCue.IncreaseWeight -> {
                    // The cue changes the working weight, which the lifter enters per set.
                    // Nothing structural to change; just acknowledge it.
                }

                is ProgressionCue.AimForAnotherRep -> {
                    repository.updateSessionExerciseTargets(
                        sessionExerciseId = sessionExerciseId,
                        repMin = minOf(cue.targetReps, _state.value.blocks
                            .firstOrNull { it.sessionExercise.id == sessionExerciseId }
                            ?.sessionExercise?.repMax ?: cue.targetReps)
                    )
                }
            }
            if (updateRoutine) {
                repository.applyCueToRoutine(sessionId, sessionExerciseId, cue)
            }
            dismissCue(sessionExerciseId)
            refresh()
        }
    }

    fun finish(updateRoutine: Boolean) {
        viewModelScope.launch {
            if (updateRoutine) repository.updateRoutineFromSession(sessionId)
            repository.finishSession(sessionId)
        }
    }

    fun discard() {
        viewModelScope.launch { repository.discardSession(sessionId) }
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
