package com.ironlog.app.ui.train

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ironlog.app.data.WorkoutRepository
import com.ironlog.app.data.db.ExerciseEntity
import com.ironlog.app.data.db.SessionEntity
import com.ironlog.app.sync.SyncState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class TrainUiState(
    val inProgress: SessionEntity? = null,
    val inProgressExerciseId: String? = null,
    val inProgressExerciseName: String? = null,
    val exercises: List<ExerciseEntity> = emptyList(),
    val syncState: SyncState = SyncState.DISABLED,
    val loading: Boolean = true
)

class TrainViewModel(private val repository: WorkoutRepository) : ViewModel() {

    private val _state = MutableStateFlow(TrainUiState())
    val state: StateFlow<TrainUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                repository.observeInProgressSession(),
                repository.observeExercises(),
                repository.observePrefs()
            ) { session, exercises, prefs ->
                val active = session?.let { s -> repository.sessionExercises(s.id).firstOrNull() }
                TrainUiState(
                    inProgress = session,
                    inProgressExerciseId = active?.exerciseId,
                    inProgressExerciseName = active?.exerciseName ?: session?.routineName,
                    exercises = exercises,
                    syncState = runCatching { SyncState.valueOf(prefs.lastSyncStatus) }
                        .getOrDefault(SyncState.DISABLED),
                    loading = false
                )
            }.collect { _state.value = it }
        }
    }

    /**
     * Opens an exercise's reps page. An exercise already in progress is resumed; a different
     * in-progress exercise blocks the switch so no logged rounds are ever stranded.
     */
    fun openExercise(
        exerciseId: String,
        onOpened: (String) -> Unit,
        onBlocked: (String) -> Unit
    ) {
        viewModelScope.launch {
            val inProgress = repository.inProgressSession()
            if (inProgress != null) {
                val active = repository.sessionExercises(inProgress.id).firstOrNull()
                if (active?.exerciseId == exerciseId) {
                    onOpened(inProgress.id)
                } else {
                    onBlocked(active?.exerciseName ?: inProgress.routineName)
                }
                return@launch
            }
            val sessionId = repository.startExerciseSession(exerciseId)
            onOpened(sessionId)
        }
    }

    companion object {
        fun factory(repository: WorkoutRepository) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                TrainViewModel(repository) as T
        }
    }
}
