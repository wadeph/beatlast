package com.ironlog.app.ui.progress

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ironlog.app.domain.ExerciseSessionSnapshot
import com.ironlog.app.domain.MuscleGroup
import com.ironlog.app.domain.Progress
import com.ironlog.app.domain.SetSnapshot
import com.ironlog.app.domain.SetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProgressEntryMenuTest {

    @get:Rule
    val rule = createComposeRule()

    private val dayMillis = 86_400_000L

    private fun snapshot(sessionId: String, reps: Int, day: Long) = ExerciseSessionSnapshot(
        sessionId = sessionId,
        sessionStartedAt = day * dayMillis,
        exerciseId = "builtin:bench-press",
        exerciseName = "Barbell Bench Press",
        muscle = MuscleGroup.CHEST,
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

    @Test
    fun longPressShowsThreeOptionsAndEditDeleteCancelBehaveAsExpected() {
        val snapshots = listOf(
            snapshot("bench-newer", 10, 5),
            snapshot("bench-older", 8, 2)
        )
        val state = ProgressUiState(
            entries = buildFinishedEntries(snapshots),
            selectedExerciseId = "builtin:bench-press",
            selectedExerciseName = "Barbell Bench Press",
            history = Progress.buildHistory(snapshots),
            loading = false
        )
        var editedId: String? = null
        var deletedId: String? = null

        rule.setContent {
            ProgressScreen(
                state = state,
                onSelectEntry = { _, _ -> },
                onBackToList = {},
                onEditHistoryEntry = { editedId = it },
                onDeleteHistoryEntry = { deletedId = it }
            )
        }

        // A normal tap does not open the popup menu.
        rule.onNodeWithTag("history-card-0").performClick()
        rule.onNodeWithTag("history-menu-edit").assertDoesNotExist()

        // Long-press shows Edit, Delete, Cancel; Cancel dismisses without any action.
        rule.onNodeWithTag("history-card-0").performTouchInput { longClick() }
        rule.onNodeWithTag("history-menu-edit").assertIsDisplayed()
        rule.onNodeWithTag("history-menu-delete").assertIsDisplayed()
        rule.onNodeWithTag("history-menu-cancel").assertIsDisplayed()
        rule.onNodeWithText("Edit").assertIsDisplayed()
        rule.onNodeWithText("Delete").assertIsDisplayed()
        rule.onNodeWithText("Cancel").assertIsDisplayed()

        rule.onNodeWithTag("history-menu-cancel").performClick()
        rule.onNodeWithTag("history-menu-edit").assertDoesNotExist()
        rule.onNodeWithTag("history-menu-delete").assertDoesNotExist()
        rule.onNodeWithTag("history-menu-cancel").assertDoesNotExist()
        assertNull(editedId)
        assertNull(deletedId)

        // Long-press -> Edit passes the tapped entry's session id and closes menu.
        rule.onNodeWithTag("history-card-0").performTouchInput { longClick() }
        rule.onNodeWithTag("history-menu-edit").performClick()
        assertEquals("bench-newer", editedId)
        assertNull(deletedId)
        rule.onNodeWithTag("history-menu-edit").assertDoesNotExist()

        // Long-press second card -> Delete passes that entry's session id and closes menu.
        rule.onNodeWithTag("history-card-1").performTouchInput { longClick() }
        rule.onNodeWithTag("history-menu-delete").performClick()
        assertEquals("bench-older", deletedId)
        rule.onNodeWithTag("history-menu-delete").assertDoesNotExist()
        rule.onAllNodesWithText("Cancel").assertCountEquals(0)
    }
}
