package com.ironlog.app.ui.routines

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ironlog.app.data.RoutineDetail
import com.ironlog.app.data.RoutineItem
import com.ironlog.app.data.WorkoutRepository
import com.ironlog.app.data.db.ExerciseEntity
import com.ironlog.app.data.db.RoutineEntity
import com.ironlog.app.domain.MuscleGroup
import com.ironlog.app.domain.Units
import com.ironlog.app.domain.WeightUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class RoutinesUiState(
    val routines: List<RoutineEntity> = emptyList(),
    val detail: RoutineDetail? = null,
    val exercises: List<ExerciseEntity> = emptyList(),
    val unit: WeightUnit = WeightUnit.KG,
    val defaultIncrementKg: Double = 2.5,
    val defaultRestSeconds: Int = 120,
    val loading: Boolean = true
)

class RoutinesViewModel(private val repository: WorkoutRepository) : ViewModel() {

    private val _state = MutableStateFlow(RoutinesUiState())
    val state: StateFlow<RoutinesUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeRoutines().collect { routines ->
                _state.value = _state.value.copy(routines = routines, loading = false)
            }
        }
        viewModelScope.launch {
            repository.observeExercises().collect { exercises ->
                _state.value = _state.value.copy(exercises = exercises)
            }
        }
        viewModelScope.launch {
            repository.observePrefs().collect { prefs ->
                _state.value = _state.value.copy(
                    unit = WeightUnit.fromName(prefs.unit),
                    defaultIncrementKg = prefs.defaultIncrementKg,
                    defaultRestSeconds = prefs.defaultRestSeconds
                )
            }
        }
    }

    fun openRoutine(routineId: String) {
        viewModelScope.launch {
            repository.observeRoutineDetail(routineId).collect { detail ->
                _state.value = _state.value.copy(detail = detail)
            }
        }
    }

    fun createRoutine(name: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val id = repository.createRoutine(name)
            onCreated(id)
        }
    }

    fun renameRoutine(routine: RoutineEntity, name: String) {
        viewModelScope.launch { repository.renameRoutine(routine, name) }
    }

    fun deleteRoutine(routine: RoutineEntity) {
        viewModelScope.launch { repository.deleteRoutine(routine) }
    }

    fun addExercise(routineId: String, exerciseId: String) {
        viewModelScope.launch {
            val prefs = repository.prefs()
            repository.addExerciseToRoutine(
                routineId = routineId,
                exerciseId = exerciseId,
                restSeconds = prefs.defaultRestSeconds,
                incrementKg = prefs.defaultIncrementKg
            )
        }
    }

    fun updateItem(
        item: RoutineItem,
        workingSets: Int? = null,
        repMin: Int? = null,
        repMax: Int? = null,
        restSeconds: Int? = null,
        incrementKg: Double? = null
    ) {
        viewModelScope.launch {
            repository.updateRoutineExercise(
                item.routineExercise.copy(
                    workingSets = workingSets ?: item.routineExercise.workingSets,
                    repMin = repMin ?: item.routineExercise.repMin,
                    repMax = repMax ?: item.routineExercise.repMax,
                    restSeconds = restSeconds ?: item.routineExercise.restSeconds,
                    incrementKg = incrementKg ?: item.routineExercise.incrementKg
                )
            )
        }
    }

    fun removeItem(item: RoutineItem) {
        viewModelScope.launch { repository.removeRoutineExercise(item.routineExercise) }
    }

    fun moveItem(item: RoutineItem, delta: Int) {
        viewModelScope.launch { repository.moveRoutineExercise(item.routineExercise, delta) }
    }

    fun createCustomExercise(name: String, muscle: MuscleGroup, bodyweight: Boolean): String? {
        var id: String? = null
        viewModelScope.launch {
            id = repository.createCustomExercise(name, muscle, bodyweight)
        }
        return id
    }

    fun incrementDisplay(kg: Double): String =
        Units.formatWeightValue(kg, _state.value.unit)

    fun incrementFromDisplay(display: Double): Double =
        Units.toKg(display, _state.value.unit)

    companion object {
        fun factory(repository: WorkoutRepository) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                RoutinesViewModel(repository) as T
        }
    }
}
