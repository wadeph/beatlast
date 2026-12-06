package com.ironlog.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ironlog.app.data.BackupFile
import com.ironlog.app.sync.SyncJson
import com.ironlog.app.ui.progress.ProgressScreen
import com.ironlog.app.ui.progress.ProgressViewModel
import com.ironlog.app.ui.routines.RoutineDetailScreen
import com.ironlog.app.ui.routines.RoutinesListScreen
import com.ironlog.app.ui.routines.RoutinesViewModel
import com.ironlog.app.ui.settings.SettingsScreen
import com.ironlog.app.ui.settings.SettingsViewModel
import com.ironlog.app.ui.theme.IronLogTheme
import com.ironlog.app.ui.train.TrainScreen
import com.ironlog.app.ui.train.TrainViewModel
import com.ironlog.app.ui.workout.WorkoutScreen
import com.ironlog.app.ui.workout.WorkoutViewModel

enum class Tab(val label: String) {
    TRAIN("Train"),
    ROUTINES("Routines"),
    PROGRESS("Progress")
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as IronLogApp).container

        setContent {
            IronLogTheme {
                IronLogRoot(container, applicationContext)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IronLogRoot(container: AppContainer, appContext: android.content.Context) {
    var tab by remember { mutableStateOf(Tab.TRAIN) }
    var activeSessionId by remember { mutableStateOf<String?>(null) }
    var openRoutineId by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }

    val repository = container.repository

    val trainViewModel: TrainViewModel = viewModel(factory = TrainViewModel.factory(repository))
    val routinesViewModel: RoutinesViewModel =
        viewModel(factory = RoutinesViewModel.factory(repository))
    val progressViewModel: ProgressViewModel =
        viewModel(factory = ProgressViewModel.factory(repository))
    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.factory(repository, container) {
            SyncScheduler.syncNow(appContext)
        }
    )

    val trainState by trainViewModel.state.collectAsStateWithLifecycle()
    val routinesState by routinesViewModel.state.collectAsStateWithLifecycle()
    val progressState by progressViewModel.state.collectAsStateWithLifecycle()
    val settingsState by settingsViewModel.state.collectAsStateWithLifecycle()

    // A workout in progress takes over the whole screen.
    val sessionId = activeSessionId ?: trainState.inProgress?.id
    if (sessionId != null && activeSessionId != null) {
        val workoutViewModel: WorkoutViewModel =
            viewModel(key = "workout-$sessionId", factory = WorkoutViewModel.factory(repository, sessionId))
        val workoutState by workoutViewModel.state.collectAsStateWithLifecycle()

        WorkoutScreen(
            state = workoutState,
            exercises = routinesState.exercises,
            onWeightChange = workoutViewModel::setWeight,
            onRepsChange = workoutViewModel::setReps,
            onRirChange = workoutViewModel::setRir,
            onCopyPrevious = workoutViewModel::copyPrevious,
            onCopyAllPrevious = workoutViewModel::copyAllPrevious,
            onComplete = workoutViewModel::completeSet,
            onUndo = workoutViewModel::undoComplete,
            onAddSet = workoutViewModel::addSet,
            onDeleteSet = workoutViewModel::deleteSet,
            onAddExercise = workoutViewModel::addExercise,
            onSkipExercise = workoutViewModel::skipExercise,
            onRemoveExercise = workoutViewModel::removeExercise,
            onAddRest = { workoutViewModel.addRestSeconds(30) },
            onSkipRest = workoutViewModel::skipRest,
            onTickRest = workoutViewModel::tickRest,
            onApplyCue = workoutViewModel::applyCue,
            onDismissCue = workoutViewModel::dismissCue,
            onFinish = { updateRoutine ->
                workoutViewModel.finish(updateRoutine)
                activeSessionId = null
                progressViewModel.refresh()
            },
            onDiscard = {
                workoutViewModel.discard()
                activeSessionId = null
            },
            onBack = { activeSessionId = null }
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("IronLog") },
                actions = {
                    IconButton(
                        onClick = { showSettings = !showSettings },
                        modifier = Modifier.testTag("settings-button")
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { entry ->
                    NavigationBarItem(
                        selected = tab == entry && !showSettings,
                        onClick = {
                            tab = entry
                            showSettings = false
                            openRoutineId = null
                        },
                        icon = {
                            Icon(
                                imageVector = when (entry) {
                                    Tab.TRAIN -> Icons.Default.FitnessCenter
                                    Tab.ROUTINES -> Icons.Default.List
                                    Tab.PROGRESS -> Icons.Default.ShowChart
                                },
                                contentDescription = entry.label
                            )
                        },
                        label = { Text(entry.label) },
                        modifier = Modifier.testTag("tab-${entry.name.lowercase()}")
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            when {
                showSettings -> SettingsScreen(
                    state = settingsState,
                    signInIntentProvider = { container.accountManager.signInIntent() },
                    accountFromResult = { container.accountManager.accountFromIntent(it)?.name },
                    onUnitChange = settingsViewModel::setUnit,
                    onProgressionCueChange = settingsViewModel::setProgressionCue,
                    onSyncEnabledChange = settingsViewModel::setSyncEnabled,
                    onAccountConnected = settingsViewModel::onAccountConnected,
                    onAccountDisconnected = settingsViewModel::onAccountDisconnected,
                    onSyncNow = settingsViewModel::syncNow,
                    onResolveConflict = settingsViewModel::resolveConflict,
                    onSimulatedDriveChange = settingsViewModel::setSimulatedDrive,
                    exportBackupJson = {
                        SyncJson.json.encodeToString(
                            BackupFile.serializer(),
                            repository.exportBackup()
                        )
                    },
                    onImport = settingsViewModel::importBackupJson,
                    onMessageShown = settingsViewModel::clearMessage
                )

                tab == Tab.TRAIN -> TrainScreen(
                    state = trainState,
                    onResume = { activeSessionId = it },
                    onStartRoutine = { routineId ->
                        trainViewModel.startRoutine(routineId) { activeSessionId = it }
                    },
                    onStartEmpty = {
                        trainViewModel.startEmpty { activeSessionId = it }
                    },
                    onOpenSettings = { showSettings = true }
                )

                tab == Tab.ROUTINES -> {
                    val routineId = openRoutineId
                    if (routineId == null) {
                        RoutinesListScreen(
                            state = routinesState,
                            onOpen = { id ->
                                openRoutineId = id
                                routinesViewModel.openRoutine(id)
                            },
                            onCreate = { name ->
                                routinesViewModel.createRoutine(name) { id ->
                                    openRoutineId = id
                                    routinesViewModel.openRoutine(id)
                                }
                            }
                        )
                    } else {
                        RoutineDetailScreen(
                            state = routinesState,
                            onBack = { openRoutineId = null },
                            onRename = routinesViewModel::renameRoutine,
                            onDelete = routinesViewModel::deleteRoutine,
                            onAddExercise = { routinesViewModel.addExercise(routineId, it) },
                            onUpdateItem = { item, sets, min, max, rest, inc ->
                                routinesViewModel.updateItem(item, sets, min, max, rest, inc)
                            },
                            onRemoveItem = routinesViewModel::removeItem,
                            onMoveItem = routinesViewModel::moveItem,
                            onCreateExercise = { name, muscle, bodyweight ->
                                routinesViewModel.createCustomExercise(name, muscle, bodyweight)
                            }
                        )
                    }
                }

                tab == Tab.PROGRESS -> ProgressScreen(
                    state = progressState,
                    onSelectExercise = progressViewModel::selectExercise,
                    onSelectMuscle = progressViewModel::selectMuscle,
                    onChangeWeek = progressViewModel::changeWeek
                )
            }
        }
    }
}
