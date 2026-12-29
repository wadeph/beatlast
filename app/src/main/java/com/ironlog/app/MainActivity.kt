package com.ironlog.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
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

/**
 * Swipeable container for the three bottom tabs, in the same order as [Tab.entries].
 *
 * [userScrollEnabled] is turned off while the user is inside an activity's history detail so
 * edge-to-center swipes there go back to the activity list rather than switching tabs.
 */
@Composable
internal fun TabSwipePager(
    pagerState: PagerState,
    userScrollEnabled: Boolean,
    modifier: Modifier = Modifier,
    pageContent: @Composable (Tab) -> Unit
) {
    HorizontalPager(
        state = pagerState,
        userScrollEnabled = userScrollEnabled,
        modifier = modifier
            .fillMaxSize()
            .testTag("tab-pager"),
        key = { page -> Tab.entries[page].name }
    ) { page ->
        pageContent(Tab.entries[page])
    }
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
    val pagerState = rememberPagerState(
        initialPage = Tab.TRAIN.ordinal,
        pageCount = { Tab.entries.size }
    )
    val scope = rememberCoroutineScope()
    val tab = Tab.entries[pagerState.currentPage]
    var activeSessionId by remember { mutableStateOf<String?>(null) }
    // Incremented on every open so editing the same history entry twice gets a fresh ViewModel.
    var sessionOpenSeq by remember { mutableStateOf(0) }
    var blockedMessage by remember { mutableStateOf<String?>(null) }

    fun openSession(id: String) {
        sessionOpenSeq += 1
        activeSessionId = id
    }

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

    fun onTabEntered(entry: Tab) {
        // Never leave an activity detail open in the background Progress page.
        progressViewModel.closeExercise()
        when (entry) {
            Tab.ME -> profileViewModel.refreshSummary()
            Tab.PROGRESS -> progressViewModel.refresh()
            Tab.TRAIN -> Unit
        }
    }

    // Kept alive across full-screen reps/edit pages (placed above their early return), so
    // returning from Edit does not re-fire the tab-enter action and close the detail.
    LaunchedEffect(Unit) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page -> onTabEntered(Tab.entries[page]) }
    }

    // The reps page takes over the whole screen while an exercise is open.
    val sessionId = activeSessionId
    if (sessionId != null) {
        val workoutViewModel: WorkoutViewModel = viewModel(
            key = "workout-$sessionId-$sessionOpenSeq",
            factory = WorkoutViewModel.factory(repository, sessionId)
        )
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
                if (workoutState.isEditingFinished) {
                    workoutViewModel.saveEdited {
                        activeSessionId = null
                        progressViewModel.refresh()
                        profileViewModel.refreshSummary()
                    }
                } else {
                    workoutViewModel.finishExercise {
                        activeSessionId = null
                        progressViewModel.refresh()
                    }
                }
            },
            onDiscard = {
                workoutViewModel.discard {
                    activeSessionId = null
                    progressViewModel.refresh()
                }
            },
            onBack = {
                workoutViewModel.close {
                    activeSessionId = null
                    progressViewModel.refresh()
                }
            },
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
                            if (pagerState.currentPage == entry.ordinal) {
                                onTabEntered(entry)
                            } else {
                                scope.launch { pagerState.animateScrollToPage(entry.ordinal) }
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
        // Inside an activity's detail page, horizontal swipes belong to the detail back
        // gesture (and system back), not to switching tabs.
        val inProgressDetail = tab == Tab.PROGRESS && progressState.selectedExerciseId != null
        TabSwipePager(
            pagerState = pagerState,
            userScrollEnabled = !inProgressDetail,
            modifier = Modifier.padding(padding)
        ) { pageTab ->
            when (pageTab) {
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
                    onResume = { openSession(it) },
                    onOpenExercise = { exerciseId ->
                        trainViewModel.openExercise(
                            exerciseId = exerciseId,
                            onOpened = { openSession(it) },
                            onBlocked = { blockedMessage = it }
                        )
                    },
                    onOpenSettings = {
                        scope.launch { pagerState.animateScrollToPage(Tab.ME.ordinal) }
                    },
                    blockedMessage = blockedMessage,
                    onDismissBlocked = { blockedMessage = null },
                    onResumeBlocked = {
                        blockedMessage = null
                        trainState.inProgress?.let { openSession(it.id) }
                    }
                )

                Tab.PROGRESS -> ProgressScreen(
                    state = progressState,
                    onSelectEntry = progressViewModel::selectExercise,
                    onBackToList = progressViewModel::closeExercise,
                    onEditHistoryEntry = { sessionId -> openSession(sessionId) },
                    onDeleteHistoryEntry = { sessionId ->
                        progressViewModel.deleteEntry(sessionId)
                        profileViewModel.refreshSummary()
                    }
                )
            }
        }
    }
}
