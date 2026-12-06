package com.ironlog.app.ui.train

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ironlog.app.data.WorkoutRepository
import com.ironlog.app.data.db.RoutineEntity
import com.ironlog.app.data.db.SessionEntity
import com.ironlog.app.sync.SyncState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class TrainUiState(
    val inProgress: SessionEntity? = null,
    val routines: List<RoutineEntity> = emptyList(),
    val recentSessions: List<SessionEntity> = emptyList(),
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
                repository.observeRoutines(),
                repository.observeRecentSessions(10),
                repository.observePrefs()
            ) { inProgress, routines, recent, prefs ->
                TrainUiState(
                    inProgress = inProgress,
                    routines = routines,
                    recentSessions = recent.filter { it.finishedAt != null },
                    syncState = runCatching { SyncState.valueOf(prefs.lastSyncStatus) }
                        .getOrDefault(SyncState.DISABLED),
                    loading = false
                )
            }.collect { _state.value = it }
        }
    }

    fun startRoutine(routineId: String, onStarted: (String) -> Unit) {
        viewModelScope.launch {
            val sessionId = repository.startSessionFromRoutine(routineId)
            onStarted(sessionId)
        }
    }

    fun startEmpty(onStarted: (String) -> Unit) {
        viewModelScope.launch {
            val sessionId = repository.startEmptySession()
            onStarted(sessionId)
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
