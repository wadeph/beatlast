package com.ironlog.app.ui.train

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ironlog.app.data.db.ExerciseEntity
import com.ironlog.app.data.db.SessionEntity
import com.ironlog.app.domain.MuscleGroup
import com.ironlog.app.sync.SyncState

/** The dropdown categories on the Train tab, in display order. */
private data class TrainCategory(val label: String, val muscles: Set<MuscleGroup>)

private val TRAIN_CATEGORIES = listOf(
    TrainCategory("Chest", setOf(MuscleGroup.CHEST)),
    TrainCategory("Shoulders", setOf(MuscleGroup.SHOULDERS)),
    TrainCategory("Back", setOf(MuscleGroup.BACK)),
    TrainCategory(
        "Arm",
        setOf(MuscleGroup.BICEPS, MuscleGroup.TRICEPS, MuscleGroup.FOREARMS)
    )
)

@Composable
fun TrainScreen(
    state: TrainUiState,
    onResume: (String) -> Unit,
    onOpenExercise: (String) -> Unit,
    onOpenSettings: () -> Unit,
    blockedMessage: String?,
    onDismissBlocked: () -> Unit,
    onResumeBlocked: () -> Unit
) {
    // Only one dropdown is open at a time so the screen stays easy to scan.
    var expandedCategory by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Resume workout gets the most prominent position whenever a session is running.
        state.inProgress?.let { session ->
            item {
                ResumeCard(
                    session = session,
                    exerciseName = state.inProgressExerciseName,
                    onResume = { onResume(session.id) }
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Train", style = MaterialTheme.typography.titleLarge)
                SyncBadge(state.syncState, onClick = onOpenSettings)
            }
        }

        item {
            Text(
                "Pick a muscle group, then tap an exercise to record today's rounds.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        TRAIN_CATEGORIES.forEach { category ->
            val label = category.label
            val exercises = state.exercises
                .filter { MuscleGroup.fromName(it.primaryMuscle) in category.muscles }
                .sortedBy { it.name }
            item(key = "dropdown-$label") {
                ExerciseDropdown(
                    label = label,
                    exercises = exercises,
                    expanded = expandedCategory == label,
                    onToggle = {
                        expandedCategory = if (expandedCategory == label) null else label
                    },
                    onPick = onOpenExercise
                )
            }
        }
    }

    if (blockedMessage != null) {
        AlertDialog(
            onDismissRequest = onDismissBlocked,
            title = { Text("Exercise in progress") },
            text = {
                Text("Finish or discard $blockedMessage before starting another exercise.")
            },
            confirmButton = {
                TextButton(onClick = onResumeBlocked) { Text("Resume") }
            },
            dismissButton = {
                TextButton(onClick = onDismissBlocked) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExerciseDropdown(
    label: String,
    exercises: List<ExerciseEntity>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onPick: (String) -> Unit
) {
    val tag = label.lowercase()
    Card(
        modifier = Modifier.fillMaxWidth().testTag("dropdown-$tag"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${exercises.size} exercises",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse $label" else "Expand $label",
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            if (expanded) {
                HorizontalDivider()
                if (exercises.isEmpty()) {
                    Text(
                        text = "No exercises in this category yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                            .testTag("exercises-$tag"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        exercises.forEach { exercise ->
                            OutlinedButton(
                                onClick = { onPick(exercise.id) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("exercise-${exercise.id}")
                            ) {
                                Text(exercise.name)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResumeCard(
    session: SessionEntity,
    exerciseName: String?,
    onResume: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(18.dp))
            .clickable(onClick = onResume)
            .padding(20.dp)
            .testTag("resume-workout")
    ) {
        Text(
            text = "Resume workout",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = exerciseName ?: session.routineName,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Tap to continue where you left off",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun SyncBadge(state: SyncState, onClick: () -> Unit) {
    val (label, color) = when (state) {
        SyncState.UP_TO_DATE -> "Synced" to MaterialTheme.colorScheme.primary
        SyncState.PENDING -> "Changes pending" to MaterialTheme.colorScheme.tertiary
        SyncState.SYNCING -> "Syncing…" to MaterialTheme.colorScheme.primary
        SyncState.NEEDS_RECONNECT -> "Reconnect needed" to MaterialTheme.colorScheme.error
        SyncState.ERROR -> "Sync error" to MaterialTheme.colorScheme.error
        SyncState.NOT_CONNECTED -> "Not connected" to MaterialTheme.colorScheme.onSurfaceVariant
        SyncState.DISABLED -> "Sync off" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp)
    )
}
