package com.ironlog.app.ui.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ironlog.app.domain.HistoryEntry
import com.ironlog.app.domain.Units
import com.ironlog.app.domain.WeightUnit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Progress tab.
 *
 * Starts empty. Each finished exercise appears at the top of the list; tapping it opens
 * that exercise's history by date.
 */
@Composable
fun ProgressScreen(
    state: ProgressUiState,
    onSelectEntry: (String, String) -> Unit,
    onBackToList: () -> Unit
) {
    if (state.selectedExerciseId != null) {
        ExerciseHistoryView(state = state, onBack = onBackToList)
    } else {
        FinishedExerciseList(state = state, onSelectEntry = onSelectEntry)
    }
}

@Composable
private fun FinishedExerciseList(
    state: ProgressUiState,
    onSelectEntry: (String, String) -> Unit
) {
    val formatter = remember { SimpleDateFormat("MM-dd-yyyy", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("Progress", style = MaterialTheme.typography.titleLarge) }

        when {
            state.loading -> item {
                Text(
                    "Loading…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            state.entries.isEmpty() -> item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("progress-empty")
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text(
                            "Nothing finished yet",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Finish an exercise on the Train tab and it will appear here at the " +
                                "top. Tap it to see its history.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            else -> items(state.entries, key = { it.entryId }) { entry ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectEntry(entry.exerciseId, entry.exerciseName) }
                        .testTag("progress-entry-${entry.entryId}")
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = entry.exerciseName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = entry.muscle.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = formatter.format(Date(entry.startedAt)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "${entry.roundCount} round" + (if (entry.roundCount == 1) "" else "s") +
                                " · " + entry.workingSets.joinToString("   ") { set ->
                                    val weight = if (set.weightKg == 0.0) "BW" else {
                                        "${Units.formatWeightValue(set.weightKg, state.unit)} ${state.unit.label}"
                                    }
                                    "$weight × ${set.reps}"
                                },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Tap to see history",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExerciseHistoryView(
    state: ProgressUiState,
    onBack: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("MM-dd-yyyy", Locale.getDefault()) }
    val currentOnBack by rememberUpdatedState(onBack)
    val swipeThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("progress-history")
            // Swiping either left or right past the threshold returns to the activities list.
            // Vertical drags are left to the list so scrolling history still works.
            .pointerInput(Unit) {
                var totalHorizontalDrag = 0f
                detectHorizontalDragGestures(
                    onDragStart = { totalHorizontalDrag = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        totalHorizontalDrag += dragAmount
                    },
                    onDragCancel = { totalHorizontalDrag = 0f },
                    onDragEnd = {
                        if (abs(totalHorizontalDrag) >= swipeThresholdPx) currentOnBack()
                        totalHorizontalDrag = 0f
                    }
                )
            },
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onBack,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("history-back")
                ) { Text("‹ Back") }
                Text(
                    text = state.selectedExerciseName ?: "Exercise history",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Text(
                text = "History by date, newest first. Improved sets are highlighted.\n" +
                    "Swipe left or right to go back to the activities list.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (state.history.isEmpty()) {
            item {
                Text(
                    "No finished sessions for this exercise yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            // No key here: a history entry is already scoped to one exercise, and a missing
            // key can never crash the list even if legacy data repeats a session id.
            items(state.history) { entry ->
                HistoryCard(entry = entry, unit = state.unit, formatter = formatter)
            }
        }
    }
}

@Composable
private fun HistoryCard(
    entry: HistoryEntry,
    unit: WeightUnit,
    formatter: SimpleDateFormat
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(formatter.format(Date(entry.startedAt)), style = MaterialTheme.typography.titleMedium)
                if (entry.hasImprovement) {
                    Text(
                        text = "Improved",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            entry.sets.forEachIndexed { index, set ->
                val improved = set.moreRepsAtSameWeight || set.moreWeightAtSameReps
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .background(
                            if (improved) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            else Color.Transparent,
                            RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Round ${index + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.width(70.dp)
                    )
                    Text(
                        text = if (set.weightKg == 0.0) {
                            "BW × ${set.reps}"
                        } else {
                            "${Units.formatWeightValue(set.weightKg, unit)} ${unit.label} × ${set.reps}"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.weight(1f))
                    if (set.moreRepsAtSameWeight) {
                        Text(
                            text = "+reps",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (set.moreWeightAtSameReps) {
                        Text(
                            text = "+weight",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
