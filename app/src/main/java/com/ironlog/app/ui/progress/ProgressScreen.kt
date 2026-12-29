package com.ironlog.app.ui.progress

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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

/**
 * Progress tab.
 *
 * Starts empty. Each activity appears once as its own bar; tapping a bar opens that
 * activity's dated entries, and only those entries are listed inside it.
 */
@Composable
fun ProgressScreen(
    state: ProgressUiState,
    onSelectEntry: (String, String) -> Unit,
    onBackToList: () -> Unit,
    onEditHistoryEntry: (String) -> Unit = {},
    onDeleteHistoryEntry: (String) -> Unit = {}
) {
    if (state.selectedExerciseId != null) {
        ExerciseHistoryView(
            state = state,
            onBack = onBackToList,
            onEditEntry = onEditHistoryEntry,
            onDeleteEntry = onDeleteHistoryEntry
        )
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
                                "top. Each activity appears once; tap it to see its entries.",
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
                            text = "${entry.sessionCount} " +
                                (if (entry.sessionCount == 1) "entry" else "entries") +
                                " · Tap to see all",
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
    onBack: () -> Unit,
    onEditEntry: (String) -> Unit,
    onDeleteEntry: (String) -> Unit
) {
    // With gesture navigation the OS claims the outermost left/right edge and fires a
    // system Back event. Route that back to the activities list instead of closing the app.
    BackHandler { onBack() }

    var menuEntry by remember { mutableStateOf<HistoryEntry?>(null) }

    val formatter = remember { SimpleDateFormat("MM-dd-yyyy", Locale.getDefault()) }
    val currentOnBack by rememberUpdatedState(onBack)
    val edgeZonePx = with(LocalDensity.current) { 48.dp.toPx() }
    val swipeThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("progress-history")
            // Only swipes starting on the left/right screen edge and moving inward toward
            // the center return to the activities list. Swipes in the middle do not.
            // Vertical drags are left to the list so scrolling entries still works.
            .pointerInput(Unit) {
                var startOffset = Offset.Zero
                var totalHorizontalDrag = 0f
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        startOffset = offset
                        totalHorizontalDrag = 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        totalHorizontalDrag += dragAmount
                    },
                    onDragCancel = { totalHorizontalDrag = 0f },
                    onDragEnd = {
                        val startedOnLeftEdge = startOffset.x <= edgeZonePx
                        val startedOnRightEdge = startOffset.x >= size.width.toFloat() - edgeZonePx
                        val leftEdgeToCenter = startedOnLeftEdge &&
                            totalHorizontalDrag >= swipeThresholdPx
                        val rightEdgeToCenter = startedOnRightEdge &&
                            totalHorizontalDrag <= -swipeThresholdPx
                        if (leftEdgeToCenter || rightEdgeToCenter) currentOnBack()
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
                text = "Entries by date, newest first. Improved sets are highlighted.\n" +
                    "Long-press an entry for Edit, Delete or Cancel.\n" +
                    "Swipe in from the left or right screen edge toward the center to go back.",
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
            itemsIndexed(state.history) { index, entry ->
                Box(modifier = Modifier.fillMaxWidth()) {
                    HistoryCard(
                        entry = entry,
                        unit = state.unit,
                        formatter = formatter,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(entry.sessionId) {
                                detectTapGestures(
                                    onLongPress = { menuEntry = entry }
                                )
                            }
                            .testTag("history-card-$index")
                    )
                    DropdownMenu(
                        expanded = menuEntry?.let { it === entry } == true,
                        onDismissRequest = { menuEntry = null }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Edit") },
                            onClick = {
                                val targetId = entry.sessionId
                                menuEntry = null
                                onEditEntry(targetId)
                            },
                            modifier = Modifier.testTag("history-menu-edit")
                        )
                        DropdownMenuItem(
                            text = { Text("Delete") },
                            onClick = {
                                val targetId = entry.sessionId
                                menuEntry = null
                                onDeleteEntry(targetId)
                            },
                            modifier = Modifier.testTag("history-menu-delete")
                        )
                        DropdownMenuItem(
                            text = { Text("Cancel") },
                            onClick = { menuEntry = null },
                            modifier = Modifier.testTag("history-menu-cancel")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryCard(
    entry: HistoryEntry,
    unit: WeightUnit,
    formatter: SimpleDateFormat,
    modifier: Modifier = Modifier
) {
    Card(modifier) {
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
