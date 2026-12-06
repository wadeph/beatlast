package com.ironlog.app.ui.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ironlog.app.data.WorkoutRepository
import com.ironlog.app.data.db.ExerciseEntity
import com.ironlog.app.domain.ExerciseSessionSnapshot
import com.ironlog.app.domain.HistoryEntry
import com.ironlog.app.domain.MuscleGroup
import com.ironlog.app.domain.Progress
import com.ironlog.app.domain.WeeklyVolume
import com.ironlog.app.domain.WeightUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ProgressUiState(
    val unit: WeightUnit = WeightUnit.KG,
    val exercises: List<ExerciseEntity> = emptyList(),
    val selectedExerciseId: String? = null,
    val history: List<HistoryEntry> = emptyList(),
    val weekly: WeeklyVolume? = null,
    val selectedMuscle: MuscleGroup? = null,
    val weekOffset: Int = 0,
    val loading: Boolean = true
) {
    val selectedMuscleDetail
        get() = weekly?.muscles?.firstOrNull { it.muscle == selectedMuscle }
}

class ProgressViewModel(private val repository: WorkoutRepository) : ViewModel() {

    private val _state = MutableStateFlow(ProgressUiState())
    val state: StateFlow<ProgressUiState> = _state.asStateFlow()

    private var snapshots: List<ExerciseSessionSnapshot> = emptyList()

    init {
        viewModelScope.launch {
            repository.observeExercises().collect { exercises ->
                _state.value = _state.value.copy(exercises = exercises)
            }
        }
        viewModelScope.launch {
            repository.observePrefs().collect { prefs ->
                _state.value = _state.value.copy(unit = WeightUnit.fromName(prefs.unit))
            }
        }
        viewModelScope.launch { reload() }
    }

    private suspend fun reload() {
        snapshots = repository.exerciseHistory()
        val exerciseId = _state.value.selectedExerciseId
            ?: snapshots.firstOrNull()?.exerciseId
        _state.value = _state.value.copy(
            selectedExerciseId = exerciseId,
            history = exerciseId?.let { Progress.buildHistory(snapshots.filter { s -> s.exerciseId == it }) }
                .orEmpty(),
            weekly = weeklyFor(_state.value.weekOffset),
            loading = false
        )
    }

    private fun weeklyFor(offset: Int): WeeklyVolume {
        val reference = System.currentTimeMillis() + offset * 7L * 24 * 60 * 60 * 1000
        return Progress.weeklyVolume(snapshots, reference)
    }

    fun selectExercise(exerciseId: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(
                selectedExerciseId = exerciseId,
                history = Progress.buildHistory(snapshots.filter { it.exerciseId == exerciseId }),
                selectedMuscle = null
            )
        }
    }

    fun selectMuscle(muscle: MuscleGroup?) {
        _state.value = _state.value.copy(selectedMuscle = muscle)
    }

    fun changeWeek(delta: Int) {
        viewModelScope.launch {
            val offset = _state.value.weekOffset + delta
            _state.value = _state.value.copy(
                weekOffset = offset,
                weekly = weeklyFor(offset),
                selectedMuscle = null
            )
        }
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
