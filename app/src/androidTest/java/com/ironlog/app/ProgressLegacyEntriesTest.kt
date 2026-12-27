package com.ironlog.app

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ironlog.app.domain.HistoryEntry
import com.ironlog.app.domain.HistorySet
import com.ironlog.app.domain.MuscleGroup
import com.ironlog.app.domain.SetSnapshot
import com.ironlog.app.domain.SetType
import com.ironlog.app.ui.progress.FinishedExerciseEntry
import com.ironlog.app.ui.progress.ProgressScreen
import com.ironlog.app.ui.progress.ProgressUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regression guard for the Progress tab crash.
 *
 * History written by the routine-based versions has several exercises inside one session.
 * Rendering those rows used to crash the lazy list because the key was the shared session id.
 */
@RunWith(AndroidJUnit4::class)
class ProgressLegacyEntriesTest {

    @get:Rule
    val rule = createComposeRule()

    private val sets = listOf(
        SetSnapshot(
            id = "set-1",
            position = 0,
            type = SetType.WORKING,
            weightKg = 80.0,
            reps = 10,
            rir = null,
            completed = true
        )
    )

    private fun entry(entryId: String, exerciseId: String, name: String, muscle: MuscleGroup) =
        FinishedExerciseEntry(
            entryId = entryId,
            sessionId = "legacy-session-1",
            exerciseId = exerciseId,
            exerciseName = name,
            muscle = muscle,
            startedAt = 1_000L,
            workingSets = sets
        )

    @Test
    fun legacySessionWithSeveralExercisesRendersWithoutCrashing() {
        val state = ProgressUiState(
            entries = listOf(
                entry("legacy-session-1:builtin:bench-press:0", "builtin:bench-press", "Barbell Bench Press", MuscleGroup.CHEST),
                entry("legacy-session-1:builtin:overhead-press:1", "builtin:overhead-press", "Overhead Press", MuscleGroup.SHOULDERS)
            ),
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
        // Dates on the Progress tab use MM-DD-YYYY, not the old "EEE d MMM yyyy, HH:mm" style.
        val expectedDate = java.text.SimpleDateFormat("MM-dd-yyyy", java.util.Locale.getDefault())
            .format(java.util.Date(1_000L))
        rule.onAllNodesWithText(expectedDate).assertCountEquals(2)
        rule.onNodeWithText("Overhead Press").performClick()
        assertEquals("builtin:overhead-press", opened)
    }

    @Test
    fun swipingLeftOrRightOnHistoryReturnsToActivitiesList() {
        val state = ProgressUiState(
            selectedExerciseId = "builtin:bench-press",
            selectedExerciseName = "Barbell Bench Press",
            history = listOf(
                HistoryEntry(
                    sessionId = "session-1",
                    startedAt = 1_000L,
                    sets = listOf(
                        HistorySet(
                            position = 0,
                            weightKg = 80.0,
                            reps = 10,
                            rir = null,
                            moreRepsAtSameWeight = false,
                            moreWeightAtSameReps = false
                        )
                    )
                )
            ),
            loading = false
        )
        var backCount = 0

        rule.setContent {
            ProgressScreen(
                state = state,
                onSelectEntry = { _, _ -> },
                onBackToList = { backCount++ }
            )
        }

        rule.onNodeWithTag("progress-history").performTouchInput { swipeLeft() }
        rule.runOnIdle { assertEquals(1, backCount) }

        rule.onNodeWithTag("progress-history").performTouchInput { swipeRight() }
        rule.runOnIdle { assertEquals(2, backCount) }
    }
}
