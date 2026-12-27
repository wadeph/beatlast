package com.ironlog.app.ui.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ironlog.app.data.WorkoutRepository
import com.ironlog.app.domain.ExerciseSessionSnapshot
import com.ironlog.app.domain.HistoryEntry
import com.ironlog.app.domain.Progress
import com.ironlog.app.domain.WeightUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ProgressUiState(
    val unit: WeightUnit = WeightUnit.KG,
    val entries: List<FinishedExerciseEntry> = emptyList(),
    val selectedExerciseId: String? = null,
    val selectedExerciseName: String? = null,
    val history: List<HistoryEntry> = emptyList(),
    val loading: Boolean = true
)

/**
 * Backs the Progress tab: a list of finished exercises, newest first, and the history of
 * whichever exercise the user taps.
 */
class ProgressViewModel(private val repository: WorkoutRepository) : ViewModel() {

    private val _state = MutableStateFlow(ProgressUiState())
    val state: StateFlow<ProgressUiState> = _state.asStateFlow()

    private var snapshots: List<ExerciseSessionSnapshot> = emptyList()

    init {
        viewModelScope.launch {
            repository.observePrefs().collect { prefs ->
                _state.value = _state.value.copy(unit = WeightUnit.fromName(prefs.unit))
            }
        }
        viewModelScope.launch { reload() }
    }

    private suspend fun reload() {
        snapshots = repository.exerciseHistory()
        val entries = buildFinishedEntries(snapshots)
        val selectedId = _state.value.selectedExerciseId
        val history = selectedId
            ?.let { id -> Progress.buildHistory(snapshots.filter { it.exerciseId == id }) }
            .orEmpty()
        _state.value = _state.value.copy(
            entries = entries,
            history = history,
            loading = false
        )
    }

    /** Tapping a finished exercise opens its history by date. */
    fun selectExercise(exerciseId: String, exerciseName: String) {
        _state.value = _state.value.copy(
            selectedExerciseId = exerciseId,
            selectedExerciseName = exerciseName,
            history = Progress.buildHistory(snapshots.filter { it.exerciseId == exerciseId })
        )
    }

    fun closeExercise() {
        _state.value = _state.value.copy(
            selectedExerciseId = null,
            selectedExerciseName = null,
            history = emptyList()
        )
    }

    fun refresh() {
        viewModelScope.launch { reload() }
    }

    companion object {
        fun factory(repository: WorkoutRepository) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ProgressViewModel(repository) as T
        }
    }
}
