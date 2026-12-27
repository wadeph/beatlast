package com.ironlog.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import com.ironlog.app.ui.profile.ProfileScreen
import com.ironlog.app.ui.profile.ProfileViewModel
import com.ironlog.app.ui.theme.IronLogTheme
import com.ironlog.app.ui.train.TrainScreen
import com.ironlog.app.ui.train.TrainViewModel
import com.ironlog.app.ui.workout.WorkoutScreen
import com.ironlog.app.ui.workout.WorkoutViewModel

enum class Tab(val label: String) {
    TRAIN("Train"),
    PROGRESS("Progress"),
    ME("Me")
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
    var blockedMessage by remember { mutableStateOf<String?>(null) }

    val repository = container.repository

    val trainViewModel: TrainViewModel = viewModel(factory = TrainViewModel.factory(repository))
    val progressViewModel: ProgressViewModel =
        viewModel(factory = ProgressViewModel.factory(repository))
    val profileViewModel: ProfileViewModel = viewModel(
        factory = ProfileViewModel.factory(repository, container) {
            SyncScheduler.syncNow(appContext)
        }
    )

    val trainState by trainViewModel.state.collectAsStateWithLifecycle()
    val progressState by progressViewModel.state.collectAsStateWithLifecycle()
    val profileState by profileViewModel.state.collectAsStateWithLifecycle()

    // The reps page takes over the whole screen while an exercise is open.
    val sessionId = activeSessionId
    if (sessionId != null) {
        val workoutViewModel: WorkoutViewModel =
            viewModel(key = "workout-$sessionId", factory = WorkoutViewModel.factory(repository, sessionId))
        val workoutState by workoutViewModel.state.collectAsStateWithLifecycle()

        WorkoutScreen(
            state = workoutState,
            onWeightChange = workoutViewModel::setWeight,
            onRepsChange = workoutViewModel::setReps,
            onCopyPrevious = workoutViewModel::copyPrevious,
            onComplete = workoutViewModel::completeSet,
            onUndo = workoutViewModel::undoComplete,
            onAddRound = workoutViewModel::addRound,
            onDeleteRound = workoutViewModel::deleteRound,
            onAddRest = { workoutViewModel.addRestSeconds(30) },
            onSkipRest = workoutViewModel::skipRest,
            onTickRest = workoutViewModel::tickRest,
            onApplyCue = workoutViewModel::applyCue,
            onDismissCue = workoutViewModel::dismissCue,
            onDone = {
                workoutViewModel.finishExercise {
                    activeSessionId = null
                    progressViewModel.refresh()
                }
            },
            onDiscard = {
                workoutViewModel.discard {
                    activeSessionId = null
                }
            },
            onBack = { activeSessionId = null },
            onMessageShown = workoutViewModel::clearMessage
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("IronLog") })
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { entry ->
                    NavigationBarItem(
                        selected = tab == entry,
                        onClick = {
                            tab = entry
                            when (entry) {
                                Tab.ME -> profileViewModel.refreshSummary()
                                Tab.PROGRESS -> {
                                    progressViewModel.closeExercise()
                                    progressViewModel.refresh()
                                }
                                Tab.TRAIN -> Unit
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = when (entry) {
                                    Tab.TRAIN -> Icons.Default.FitnessCenter
                                    Tab.PROGRESS -> Icons.Default.ShowChart
                                    Tab.ME -> Icons.Default.Person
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
            when (tab) {
                Tab.ME -> ProfileScreen(
                    state = profileState,
                    signInIntentProvider = { container.accountManager.signInIntent() },
                    signInResultOf = { container.accountManager.handleSignInResult(it) },
                    onSignInResult = profileViewModel::onSignInResult,
                    onUnitChange = profileViewModel::setUnit,
                    onProgressionCueChange = profileViewModel::setProgressionCue,
                    onSyncEnabledChange = profileViewModel::setSyncEnabled,
                    onAccountDisconnected = profileViewModel::onAccountDisconnected,
                    onSyncNow = profileViewModel::syncNow,
                    onResolveConflict = profileViewModel::resolveConflict,
                    onSimulatedDriveChange = profileViewModel::setSimulatedDrive,
                    exportBackupJson = {
                        SyncJson.json.encodeToString(
                            BackupFile.serializer(),
                            repository.exportBackup()
                        )
                    },
                    onImport = profileViewModel::importBackupJson,
                    onMessageShown = profileViewModel::clearMessage
                )

                Tab.TRAIN -> TrainScreen(
                    state = trainState,
                    onResume = { activeSessionId = it },
                    onOpenExercise = { exerciseId ->
                        trainViewModel.openExercise(
                            exerciseId = exerciseId,
                            onOpened = { activeSessionId = it },
                            onBlocked = { blockedMessage = it }
                        )
                    },
                    onOpenSettings = { tab = Tab.ME },
                    blockedMessage = blockedMessage,
                    onDismissBlocked = { blockedMessage = null },
                    onResumeBlocked = {
                        blockedMessage = null
                        trainState.inProgress?.let { activeSessionId = it.id }
                    }
                )

                Tab.PROGRESS -> ProgressScreen(
                    state = progressState,
                    onSelectEntry = progressViewModel::selectExercise,
                    onBackToList = progressViewModel::closeExercise
                )
            }
        }
    }
}
