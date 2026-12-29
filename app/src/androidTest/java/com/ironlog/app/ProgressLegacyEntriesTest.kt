package com.ironlog.app.ui.progress

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ironlog.app.domain.ExerciseSessionSnapshot
import com.ironlog.app.domain.MuscleGroup
import com.ironlog.app.domain.Progress
import com.ironlog.app.domain.SetSnapshot
import com.ironlog.app.domain.SetType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Regression guard for Progress:
 *  - each activity bar is unique, and dated entries appear only inside the tapped activity
 *  - legacy multi-exercise sessions never crash the list
 *  - only edge-to-center swipes (from left or right screen edge) return to the activities list
 */
@RunWith(AndroidJUnit4::class)
class ProgressLegacyEntriesTest {

    @get:Rule
    val rule = createComposeRule()

    private fun snapshot(
        sessionId: String,
        exerciseId: String,
        name: String,
        muscle: MuscleGroup,
        reps: Int,
        startedAt: Long
    ) = ExerciseSessionSnapshot(
        sessionId = sessionId,
        sessionStartedAt = startedAt,
        exerciseId = exerciseId,
        exerciseName = name,
        muscle = muscle,
        skipped = false,
        sets = listOf(
            SetSnapshot(
                id = "$sessionId:set",
                position = 0,
                type = SetType.WORKING,
                weightKg = 80.0,
                reps = reps,
                rir = null,
                completed = true
            )
        )
    )

    // Day-spaced timestamps so MM-dd-yyyy dates are distinct on every timezone.
    private val dayMillis = 86_400_000L

    private val sampleSnapshots = listOf(
        snapshot("bench-1", "builtin:bench-press", "Barbell Bench Press", MuscleGroup.CHEST, 8, 1 * dayMillis),
        snapshot("bench-2", "builtin:bench-press", "Barbell Bench Press", MuscleGroup.CHEST, 10, 2 * dayMillis),
        snapshot("bench-3", "builtin:bench-press", "Barbell Bench Press", MuscleGroup.CHEST, 12, 3 * dayMillis),
        snapshot("ohp-1", "builtin:overhead-press", "Overhead Press", MuscleGroup.SHOULDERS, 9, 5 * dayMillis)
    )

    private fun stateForHistory(): ProgressUiState {
        val selectedId = "builtin:bench-press"
        return ProgressUiState(
            entries = buildFinishedEntries(sampleSnapshots),
            selectedExerciseId = selectedId,
            selectedExerciseName = "Barbell Bench Press",
            history = Progress.buildHistory(sampleSnapshots.filter { it.exerciseId == selectedId }),
            loading = false
        )
    }

    @Test
    fun activityBarsDoNotDuplicateAndEntriesOnlyShowInsideActivity() {
        val entries = buildFinishedEntries(sampleSnapshots)
        assertEquals(2, entries.size)

        rule.setContent {
            var selected by remember { mutableStateOf<String?>(null) }
            val state = ProgressUiState(
                entries = entries,
                selectedExerciseId = selected,
                selectedExerciseName = entries.firstOrNull { it.exerciseId == selected }?.exerciseName,
                history = selected?.let { id ->
                    Progress.buildHistory(sampleSnapshots.filter { it.exerciseId == id })
                }.orEmpty(),
                loading = false
            )
            ProgressScreen(
                state = state,
                onSelectEntry = { id, _ -> selected = id },
                onBackToList = { selected = null }
            )
        }

        // Main list: one bar per activity, even though bench was logged 3 times.
        rule.onAllNodesWithText("Barbell Bench Press").assertCountEquals(1)
        rule.onAllNodesWithText("Overhead Press").assertCountEquals(1)
        rule.onNodeWithText("3 entries · Tap to see all").assertIsDisplayed()
        rule.onNodeWithText("1 entry · Tap to see all").assertIsDisplayed()

        val dateFormat = SimpleDateFormat("MM-dd-yyyy", Locale.getDefault())
        val latestBenchDate = dateFormat.format(Date(3 * dayMillis))
        val otherActivityDate = dateFormat.format(Date(5 * dayMillis))
        rule.onAllNodesWithText(latestBenchDate).assertCountEquals(1)
        rule.onAllNodesWithText(otherActivityDate).assertCountEquals(1)

        // Open bench: its three dated entries appear inside, other activities' bars do not.
        rule.onNodeWithText("Barbell Bench Press").performClick()
        rule.onNodeWithTag("progress-history").assertIsDisplayed()
        rule.onAllNodesWithText("Round 1").assertCountEquals(3)
        rule.onAllNodesWithText(otherActivityDate).assertCountEquals(0)

        // Back returns to the unique activities list.
        rule.onNodeWithTag("history-back").performClick()
        rule.onAllNodesWithText("Barbell Bench Press").assertCountEquals(1)
        rule.onAllNodesWithText("Overhead Press").assertCountEquals(1)
    }

    @Test
    fun legacyMultiExerciseSessionEntriesCollapseToUniqueActivityBarsWithoutCrashing() {
        val legacySnapshots = listOf(
            snapshot("legacy-1", "builtin:bench-press", "Barbell Bench Press", MuscleGroup.CHEST, 10, 1_000L),
            snapshot("legacy-1", "builtin:overhead-press", "Overhead Press", MuscleGroup.SHOULDERS, 8, 1_000L)
        )
        val state = ProgressUiState(
            entries = buildFinishedEntries(legacySnapshots),
            loading = false
        )
        var opened: String? = null

        rule.setContent {
            ProgressScreen(
                state = state,
                onSelectEntry = { exerciseId, _ -> opened = exerciseId },
                onBackToList = {}
            )
        }

        rule.onNodeWithText("Barbell Bench Press").assertIsDisplayed()
        rule.onNodeWithText("Overhead Press").assertIsDisplayed()
        rule.onNodeWithText("Overhead Press").performClick()
        assertEquals("builtin:overhead-press", opened)
    }

    @Test
    fun swipingInFromLeftOrRightScreenEdgeTowardCenterReturnsToList() {
        var backCount = 0
        rule.setContent {
            ProgressScreen(
                state = stateForHistory(),
                onSelectEntry = { _, _ -> },
                onBackToList = { backCount++ }
            )
        }

        val bounds = rule.onNodeWithTag("progress-history").fetchSemanticsNode().boundsInRoot
        val w = bounds.width
        val h = bounds.height

        // Left screen edge -> toward center (rightward)
        rule.onNodeWithTag("progress-history").performTouchInput {
            swipe(
                start = Offset(4f, h / 2f),
                end = Offset(w * 0.45f, h / 2f),
                durationMillis = 200
            )
        }
        rule.runOnIdle { assertEquals(1, backCount) }

        // Right screen edge -> toward center (leftward)
        rule.onNodeWithTag("progress-history").performTouchInput {
            swipe(
                start = Offset(w - 4f, h / 2f),
                end = Offset(w * 0.55f, h / 2f),
                durationMillis = 200
            )
        }
        rule.runOnIdle { assertEquals(2, backCount) }
    }

    @Test
    fun systemBackFromGestureEdgeReturnsToActivitiesListInsteadOfClosingScreen() {
        rule.setContent {
            var selected by remember { mutableStateOf<String?>(null) }
            val entries = buildFinishedEntries(sampleSnapshots)
            ProgressScreen(
                state = ProgressUiState(
                    entries = entries,
                    selectedExerciseId = selected,
                    selectedExerciseName = entries.firstOrNull { it.exerciseId == selected }?.exerciseName,
                    history = selected?.let { id ->
                        Progress.buildHistory(sampleSnapshots.filter { it.exerciseId == id })
                    }.orEmpty(),
                    loading = false
                ),
                onSelectEntry = { id, _ -> selected = id },
                onBackToList = { selected = null }
            )
        }

        rule.onNodeWithText("Barbell Bench Press").performClick()
        rule.onNodeWithTag("progress-history").assertIsDisplayed()

        // System back (fired by an OS edge back-swipe or hardware back button) returns to list.
        Espresso.pressBack()
        rule.onNodeWithTag("progress-history").assertDoesNotExist()
        rule.onAllNodesWithText("Barbell Bench Press").assertCountEquals(1)
        rule.onAllNodesWithText("Overhead Press").assertCountEquals(1)
    }

    @Test
    fun swipingInMiddleOrShortEdgeDragDoesNotGoBack() {
        var backCount = 0
        rule.setContent {
            ProgressScreen(
                state = stateForHistory(),
                onSelectEntry = { _, _ -> },
                onBackToList = { backCount++ }
            )
        }

        val bounds = rule.onNodeWithTag("progress-history").fetchSemanticsNode().boundsInRoot
        val w = bounds.width
        val h = bounds.height

        // Middle-of-screen swipes in either direction must not navigate back.
        rule.onNodeWithTag("progress-history").performTouchInput {
            swipe(Offset(w * 0.75f, h / 2f), Offset(w * 0.25f, h / 2f), durationMillis = 200)
            swipe(Offset(w * 0.25f, h / 2f), Offset(w * 0.75f, h / 2f), durationMillis = 200)
        }
        // Swipe starting outside the left edge zone going right
        rule.onNodeWithTag("progress-history").performTouchInput {
            swipe(Offset(w * 0.35f, h / 2f), Offset(w * 0.85f, h / 2f), durationMillis = 200)
        }
        // Short drags from the edges below the threshold
        rule.onNodeWithTag("progress-history").performTouchInput {
            swipe(Offset(4f, h / 2f), Offset(24f, h / 2f), durationMillis = 100)
            swipe(Offset(w - 4f, h / 2f), Offset(w - 24f, h / 2f), durationMillis = 100)
        }

        rule.runOnIdle { assertEquals(0, backCount) }
    }
}
