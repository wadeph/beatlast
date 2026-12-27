package com.ironlog.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ironlog.app.data.db.ExerciseEntity
import com.ironlog.app.ui.train.TrainScreen
import com.ironlog.app.ui.train.TrainUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Train tab offers an Arm dropdown that gathers biceps, triceps and forearm exercises. */
@RunWith(AndroidJUnit4::class)
class TrainArmDropdownTest {

    @get:Rule
    val rule = createComposeRule()

    private val exercises = listOf(
        ExerciseEntity("builtin:bench-press", "Barbell Bench Press", "CHEST", isCustom = false),
        ExerciseEntity("builtin:dumbbell-curl", "Dumbbell Curl", "BICEPS", isCustom = false),
        ExerciseEntity("builtin:triceps-pushdown", "Triceps Pushdown", "TRICEPS", isCustom = false),
        ExerciseEntity("builtin:wrist-curl", "Wrist Curl", "FOREARMS", isCustom = false)
    )

    @Test
    fun armDropdownListsBicepsTricepsAndForearmExercises() {
        var opened: String? = null
        rule.setContent {
            TrainScreen(
                state = TrainUiState(exercises = exercises, loading = false),
                onResume = {},
                onOpenExercise = { opened = it },
                onOpenSettings = {},
                blockedMessage = null,
                onDismissBlocked = {},
                onResumeBlocked = {}
            )
        }

        rule.onNodeWithText("Arm").assertIsDisplayed().performClick()

        rule.onNodeWithText("Dumbbell Curl").assertIsDisplayed()
        rule.onNodeWithText("Triceps Pushdown").assertIsDisplayed()
        rule.onNodeWithText("Wrist Curl").assertIsDisplayed()
        // Chest exercises belong to the Chest dropdown, not Arm.
        rule.onNodeWithText("Barbell Bench Press").assertDoesNotExist()

        rule.onNodeWithText("Dumbbell Curl").performClick()
        rule.runOnIdle { assertEquals("builtin:dumbbell-curl", opened) }
    }
}
