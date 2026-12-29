package com.ironlog.app.ui.workout

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ironlog.app.domain.MuscleGroup
import com.ironlog.app.domain.ProgressionCue
import com.ironlog.app.domain.SetSnapshot
import com.ironlog.app.domain.Units
import com.ironlog.app.domain.WeightUnit
import com.ironlog.app.ui.components.NumberStepper
import kotlinx.coroutines.delay

/**
 * Reps page for one exercise.
 *
 * Round 1 is shown by default with weight and reps fields on the right; "Add Round 2" (and
 * so on) appends another row, and the Done button at the bottom finishes the exercise.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutScreen(
    state: WorkoutUiState,
    onWeightChange: (String, String) -> Unit,
    onRepsChange: (String, String) -> Unit,
    onCopyPrevious: (String, SetSnapshot) -> Unit,
    onComplete: (String) -> Unit,
    onUndo: (String) -> Unit,
    onAddRound: (String) -> Unit,
    onDeleteRound: (String) -> Unit,
    onAddRest: () -> Unit,
    onSkipRest: () -> Unit,
    onTickRest: () -> Unit,
    onApplyCue: (String, ProgressionCue) -> Unit,
    onDismissCue: (String) -> Unit,
    onDone: () -> Unit,
    onDiscard: () -> Unit,
    onBack: () -> Unit,
    onMessageShown: () -> Unit
) {
    val snackbar = remember { SnackbarHostState() }
    var showDiscardDialog by remember { mutableStateOf(false) }

    // Hardware/gesture Back behaves like the X button (restores unsaved edits in Edit mode).
    BackHandler { onBack() }

    // Rest countdown ticks from the persisted end time, so it stays correct after the app
    // was backgrounded or the process was killed.
    LaunchedEffect(!state.isEditingFinished && state.restRemainingMillis > 0) {
        while (state.restRemainingMillis > 0) {
            delay(500)
            onTickRest()
        }
    }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbar.showSnackbar(message)
            onMessageShown()
        }
    }

    LaunchedEffect(state.lastCompletedSetId) {
        val id = state.lastCompletedSetId
        if (id != null) {
            val result = snackbar.showSnackbar(
                message = "Round completed",
                actionLabel = "Undo",
                withDismissAction = true
            )
            if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                onUndo(id)
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            state.exerciseName,
                            style = MaterialTheme.typography.titleMedium
                        )
                        val subtitle = buildString {
                            if (state.muscleLabel.isNotBlank()) append(state.muscleLabel)
                            if (state.session != null) {
                                if (isNotEmpty()) append(" · ")
                                append(
                                    when {
                                        state.isEditingFinished -> "Editing"
                                        state.session.restEndsAt != null -> "Resting"
                                        else -> "In progress"
                                    }
                                )
                            }
                        }
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                },
                actions = {
                    if (!state.isEditingFinished) {
                        TextButton(onClick = { showDiscardDialog = true }) {
                            Text("Discard")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {

            if (!state.isEditingFinished && state.restRemainingMillis > 0) {
                RestTimerBar(
                    remainingMillis = state.restRemainingMillis,
                    totalSeconds = state.restTotalSeconds,
                    exerciseName = state.restExerciseName,
                    onAdd = onAddRest,
                    onSkip = onSkipRest
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(state.blocks, key = { it.sessionExercise.id }) { block ->
                    RoundsCard(
                        block = block,
                        unit = state.unit,
                        onWeightChange = onWeightChange,
                        onRepsChange = onRepsChange,
                        onCopyPrevious = onCopyPrevious,
                        onComplete = onComplete,
                        onUndo = onUndo,
                        onAddRound = onAddRound,
                        onDeleteRound = onDeleteRound,
                        onApplyCue = onApplyCue,
                        onDismissCue = onDismissCue,
                        isEditingFinished = state.isEditingFinished
                    )
                }
            }

            // Done finishes the exercise; the button sits at the bottom for one-handed use.
            Surface(tonalElevation = 3.dp) {
                Button(
                    onClick = onDone,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                        .heightIn(min = 56.dp)
                        .testTag("done-exercise")
                ) { Text(if (state.isEditingFinished) "Save" else "Done") }
            }
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Discard this exercise?") },
            text = { Text("Everything logged for this exercise will be removed.") },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    onDiscard()
                }) { Text("Discard") }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) { Text("Keep logging") }
            }
        )
    }
}

@Composable
private fun RestTimerBar(
    remainingMillis: Long,
    totalSeconds: Int,
    exerciseName: String?,
    onAdd: () -> Unit,
    onSkip: () -> Unit
) {
    val total = (totalSeconds * 1000L).coerceAtLeast(1L)
    val progress = (1f - (remainingMillis.toFloat() / total.toFloat())).coerceIn(0f, 1f)
    val seconds = ((remainingMillis + 999) / 1000).toInt()

    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Rest ${seconds / 60}:${"%02d".format(seconds % 60)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    exerciseName?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                TextButton(onClick = onAdd, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("+30s")
                }
                TextButton(onClick = onSkip, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Skip")
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(4.dp)
            )
        }
    }
}

@Composable
private fun RoundsCard(
    block: ExerciseBlock,
    unit: WeightUnit,
    onWeightChange: (String, String) -> Unit,
    onRepsChange: (String, String) -> Unit,
    onCopyPrevious: (String, SetSnapshot) -> Unit,
    onComplete: (String) -> Unit,
    onUndo: (String) -> Unit,
    onAddRound: (String) -> Unit,
    onDeleteRound: (String) -> Unit,
    onApplyCue: (String, ProgressionCue) -> Unit,
    onDismissCue: (String) -> Unit,
    isEditingFinished: Boolean = false
) {
    val se = block.sessionExercise

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = se.exerciseName,
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = "${MuscleGroup.fromName(se.primaryMuscle).label} · rest ${se.restSeconds}s",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (block.cue != null && !block.cueDismissed) {
                CueBanner(
                    cue = block.cue,
                    unit = unit,
                    onApply = { onApplyCue(se.id, block.cue) },
                    onDismiss = { onDismissCue(se.id) }
                )
            }

            Spacer(Modifier.height(8.dp))

            block.rows.forEachIndexed { index, row ->
                RoundRow(
                    row = row,
                    roundNumber = index + 1,
                    unit = unit,
                    isBodyweight = se.isBodyweight,
                    canRemove = block.rows.size > 1,
                    onWeightChange = onWeightChange,
                    onRepsChange = onRepsChange,
                    onCopyPrevious = onCopyPrevious,
                    onComplete = onComplete,
                    onUndo = onUndo,
                    onDeleteRound = onDeleteRound,
                    isEditingFinished = isEditingFinished
                )
            }

            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { onAddRound(se.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .testTag("add-round")
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Add Round ${block.rows.size + 1}")
            }
        }
    }
}

@Composable
private fun RoundRow(
    row: SetRow,
    roundNumber: Int,
    unit: WeightUnit,
    isBodyweight: Boolean,
    canRemove: Boolean,
    onWeightChange: (String, String) -> Unit,
    onRepsChange: (String, String) -> Unit,
    onCopyPrevious: (String, SetSnapshot) -> Unit,
    onComplete: (String) -> Unit,
    onUndo: (String) -> Unit,
    onDeleteRound: (String) -> Unit,
    isEditingFinished: Boolean = false
) {
    val set = row.set
    val previous = row.previous
    val fieldsEnabled = isEditingFinished || !set.completed

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(
                if (set.completed) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                else Color.Transparent,
                RoundedCornerShape(10.dp)
            )
            .padding(6.dp)
            .testTag("round-$roundNumber")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Round label on the left, with last time's result visually distinct from today.
            Column(
                modifier = Modifier
                    .weight(1.1f)
                    .heightIn(min = 56.dp)
                    .clickable(enabled = previous != null && fieldsEnabled) {
                        previous?.let { onCopyPrevious(set.id, it) }
                    }
                    .padding(top = 4.dp)
                    .testTag("previous-round-$roundNumber")
            ) {
                Text(
                    text = "Round $roundNumber",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (previous == null) {
                    Text(
                        text = "No previous",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val weightText = if (isBodyweight && previous.weightKg == 0.0) {
                        "BW"
                    } else {
                        "${Units.formatWeightValue(previous.weightKg, unit)} ${unit.label}"
                    }
                    Text(
                        text = "Last $weightText × ${previous.reps}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "tap to copy",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }

            // Today's entry: weight and reps fields on the right.
            NumberStepper(
                value = if (set.weightKg == 0.0 && isBodyweight) ""
                else Units.formatWeightValue(set.weightKg, unit),
                onValueChange = { onWeightChange(set.id, it) },
                label = if (isBodyweight && set.weightKg == 0.0) "BW" else unit.label,
                step = if (unit == WeightUnit.KG) 2.5 else 5.0,
                enabled = fieldsEnabled,
                modifier = Modifier.weight(1f)
            )
            NumberStepper(
                value = if (set.reps == 0) "" else set.reps.toString(),
                onValueChange = { onRepsChange(set.id, it) },
                label = "reps",
                step = 1.0,
                allowDecimal = false,
                enabled = fieldsEnabled,
                modifier = Modifier.weight(1f)
            )

            // Complete / undo. Large target, one tap; completing a round starts the rest timer.
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(
                        if (set.completed) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(12.dp)
                    )
                    .clickable {
                        if (set.completed) onUndo(set.id) else onComplete(set.id)
                    }
                    .testTag("complete-round-$roundNumber"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (set.completed) Icons.Default.Undo else Icons.Default.Check,
                    contentDescription = if (set.completed) "Undo round $roundNumber" else "Complete round $roundNumber",
                    tint = if (set.completed) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (canRemove) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = { onDeleteRound(set.id) },
                    modifier = Modifier.heightIn(min = 40.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Remove round $roundNumber")
                }
            }
        }
    }
}

@Composable
private fun CueBanner(
    cue: ProgressionCue,
    unit: WeightUnit,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    val text = when (cue) {
        is ProgressionCue.AimForAnotherRep ->
            "You hit ${cue.setsAtTop} of ${cue.totalSets} rounds at the top of the rep range. " +
                "Aim for ${cue.targetReps} reps at ${Units.formatWeight(cue.weightKg, unit)}."

        is ProgressionCue.IncreaseWeight ->
            "Every round reached the top of the range. " +
                "Try ${Units.formatWeight(cue.suggestedWeightKg, unit)} next time."
    }

    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
    ) {
        Column(Modifier.padding(10.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onApply) {
                    Text(
                        if (cue is ProgressionCue.IncreaseWeight) {
                            "Use ${Units.formatWeight(cue.suggestedWeightKg, unit)}"
                        } else {
                            "Apply"
                        }
                    )
                }
                TextButton(onClick = onDismiss) { Text("Not now") }
            }
        }
    }
}
