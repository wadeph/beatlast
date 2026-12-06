package com.ironlog.app.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ironlog.app.data.db.ExerciseEntity
import com.ironlog.app.data.db.SetEntity
import com.ironlog.app.domain.ProgressionCue
import com.ironlog.app.domain.SetSnapshot
import com.ironlog.app.domain.SetType
import com.ironlog.app.domain.Units
import com.ironlog.app.domain.WeightUnit
import com.ironlog.app.ui.components.NumberStepper
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutScreen(
    state: WorkoutUiState,
    exercises: List<ExerciseEntity>,
    onWeightChange: (String, String) -> Unit,
    onRepsChange: (String, String) -> Unit,
    onRirChange: (String, String) -> Unit,
    onCopyPrevious: (String, SetSnapshot) -> Unit,
    onCopyAllPrevious: (String) -> Unit,
    onComplete: (String) -> Unit,
    onUndo: (String) -> Unit,
    onAddSet: (String, SetType) -> Unit,
    onDeleteSet: (String) -> Unit,
    onAddExercise: (String) -> Unit,
    onSkipExercise: (String, Boolean) -> Unit,
    onRemoveExercise: (String) -> Unit,
    onAddRest: () -> Unit,
    onSkipRest: () -> Unit,
    onTickRest: () -> Unit,
    onApplyCue: (String, ProgressionCue, Boolean) -> Unit,
    onDismissCue: (String) -> Unit,
    onFinish: (Boolean) -> Unit,
    onDiscard: () -> Unit,
    onBack: () -> Unit
) {
    val snackbar = remember { SnackbarHostState() }
    var showAddExercise by remember { mutableStateOf(false) }
    var showFinishDialog by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var undoCandidate by remember { mutableStateOf<String?>(null) }

    // Rest countdown ticks from the persisted end time, so it stays correct after the app
    // was backgrounded or the process was killed.
    LaunchedEffect(state.restRemainingMillis > 0) {
        while (state.restRemainingMillis > 0) {
            delay(500)
            onTickRest()
        }
    }

    LaunchedEffect(state.lastCompletedSetId) {
        val id = state.lastCompletedSetId
        if (id != null) {
            undoCandidate = id
            val result = snackbar.showSnackbar(
                message = "Set completed",
                actionLabel = "Undo",
                withDismissAction = true
            )
            if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                onUndo(id)
            }
            undoCandidate = null
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            state.session?.routineName ?: "Workout",
                            style = MaterialTheme.typography.titleMedium
                        )
                        state.session?.let {
                            Text(
                                text = if (it.restEndsAt != null) "Resting" else "In progress",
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
                    TextButton(onClick = { showFinishDialog = true }) {
                        Text("Finish")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {

            if (state.restRemainingMillis > 0) {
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
                    ExerciseCard(
                        block = block,
                        unit = state.unit,
                        onWeightChange = onWeightChange,
                        onRepsChange = onRepsChange,
                        onRirChange = onRirChange,
                        onCopyPrevious = onCopyPrevious,
                        onCopyAllPrevious = onCopyAllPrevious,
                        onComplete = onComplete,
                        onUndo = onUndo,
                        onAddSet = onAddSet,
                        onDeleteSet = onDeleteSet,
                        onSkipExercise = onSkipExercise,
                        onRemoveExercise = onRemoveExercise,
                        onApplyCue = onApplyCue,
                        onDismissCue = onDismissCue
                    )
                }

                item {
                    OutlinedButton(
                        onClick = { showAddExercise = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Add exercise")
                    }
                }
            }

            Surface(tonalElevation = 3.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showDiscardDialog = true },
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                    ) { Text("Discard") }
                    Button(
                        onClick = { showFinishDialog = true },
                        modifier = Modifier.weight(2f).heightIn(min = 56.dp)
                    ) { Text("Finish workout") }
                }
            }
        }
    }

    if (showAddExercise) {
        AddExerciseDialog(
            exercises = exercises,
            onPick = {
                onAddExercise(it)
                showAddExercise = false
            },
            onDismiss = { showAddExercise = false }
        )
    }

    if (showFinishDialog) {
        FinishDialog(
            structureChanged = state.structureChanged,
            onConfirm = { updateRoutine ->
                showFinishDialog = false
                onFinish(updateRoutine)
            },
            onDismiss = { showFinishDialog = false }
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Discard this workout?") },
            text = { Text("Everything logged in this session will be removed.") },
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
private fun ExerciseCard(
    block: ExerciseBlock,
    unit: WeightUnit,
    onWeightChange: (String, String) -> Unit,
    onRepsChange: (String, String) -> Unit,
    onRirChange: (String, String) -> Unit,
    onCopyPrevious: (String, SetSnapshot) -> Unit,
    onCopyAllPrevious: (String) -> Unit,
    onComplete: (String) -> Unit,
    onUndo: (String) -> Unit,
    onAddSet: (String, SetType) -> Unit,
    onDeleteSet: (String) -> Unit,
    onSkipExercise: (String, Boolean) -> Unit,
    onRemoveExercise: (String) -> Unit,
    onApplyCue: (String, ProgressionCue, Boolean) -> Unit,
    onDismissCue: (String) -> Unit
) {
    val se = block.sessionExercise
    var expanded by remember { mutableStateOf(true) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = se.exerciseName,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.alpha(if (se.skipped) 0.5f else 1f)
                    )
                    Text(
                        text = "${se.plannedSets} × ${se.repMin}–${se.repMax} · rest ${se.restSeconds}s",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Hide" else "Show")
                }
            }

            if (block.cue != null && !block.cueDismissed && !se.skipped) {
                CueBanner(
                    cue = block.cue,
                    unit = unit,
                    onApply = { updateRoutine -> onApplyCue(se.id, block.cue, updateRoutine) },
                    onDismiss = { onDismissCue(se.id) }
                )
            }

            if (expanded && !se.skipped) {
                Spacer(Modifier.height(8.dp))
                HeaderRow()
                block.rows.forEach { row ->
                    SetRowView(
                        row = row,
                        unit = unit,
                        isBodyweight = se.isBodyweight,
                        onWeightChange = onWeightChange,
                        onRepsChange = onRepsChange,
                        onRirChange = onRirChange,
                        onCopyPrevious = onCopyPrevious,
                        onComplete = onComplete,
                        onUndo = onUndo,
                        onDeleteSet = onDeleteSet
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onAddSet(se.id, SetType.WORKING) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text("+ Working") }
                    OutlinedButton(
                        onClick = { onAddSet(se.id, SetType.WARMUP) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text("+ Warm-up") }
                }

                if (block.previous != null) {
                    TextButton(
                        onClick = { onCopyAllPrevious(se.id) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) { Text("Copy all previous results") }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = { onSkipExercise(se.id, !se.skipped) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text(if (se.skipped) "Unskip" else "Skip") }
                TextButton(
                    onClick = { onRemoveExercise(se.id) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text("Remove") }
            }
        }
    }
}

@Composable
private fun HeaderRow() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("SET", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(34.dp))
        Text(
            "PREVIOUS",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.weight(1.1f),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "TODAY",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.weight(2f),
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.width(56.dp))
    }
}

@Composable
private fun SetRowView(
    row: SetRow,
    unit: WeightUnit,
    isBodyweight: Boolean,
    onWeightChange: (String, String) -> Unit,
    onRepsChange: (String, String) -> Unit,
    onRirChange: (String, String) -> Unit,
    onCopyPrevious: (String, SetSnapshot) -> Unit,
    onComplete: (String) -> Unit,
    onUndo: (String) -> Unit,
    onDeleteSet: (String) -> Unit
) {
    val set = row.set
    val isWarmup = SetType.fromName(set.type) == SetType.WARMUP
    var showRir by remember(set.id) { mutableStateOf(set.rir != null) }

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
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Set number + type badge
            Column(modifier = Modifier.width(34.dp).padding(top = 4.dp)) {
                Text(
                    text = if (isWarmup) "W" else "${row.indexWithinType + 1}",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = if (isWarmup) "warm" else "work",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            // Previous result, visually distinct from today's entry.
            Box(
                modifier = Modifier
                    .weight(1.1f)
                    .heightIn(min = 56.dp)
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(10.dp)
                    )
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        RoundedCornerShape(10.dp)
                    )
                    .clickable(enabled = row.previous != null && !set.completed) {
                        row.previous?.let { onCopyPrevious(set.id, it) }
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                val previous = row.previous
                if (previous == null) {
                    Text(
                        text = "—",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column {
                        Text(
                            text = if (isBodyweight && previous.weightKg == 0.0) {
                                "BW × ${previous.reps}"
                            } else {
                                "${Units.formatWeightValue(previous.weightKg, unit)} × ${previous.reps}"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "tap to copy",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            }

            // Today's entry: weight and reps side by side.
            Row(
                modifier = Modifier.weight(2f),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NumberStepper(
                    value = if (set.weightKg == 0.0 && isBodyweight) ""
                    else Units.formatWeightValue(set.weightKg, unit),
                    onValueChange = { onWeightChange(set.id, it) },
                    label = if (isBodyweight && set.weightKg == 0.0) "BW" else unit.label,
                    step = if (unit == WeightUnit.KG) 2.5 else 5.0,
                    enabled = !set.completed,
                    modifier = Modifier.weight(1f)
                )
                NumberStepper(
                    value = if (set.reps == 0) "" else set.reps.toString(),
                    onValueChange = { onRepsChange(set.id, it) },
                    label = "reps",
                    step = 1.0,
                    allowDecimal = false,
                    enabled = !set.completed,
                    modifier = Modifier.weight(1f)
                )
            }

            // Complete / undo. Large target, one tap.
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
                    .testTag("complete-${set.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (set.completed) Icons.Default.Undo else Icons.Default.Check,
                    contentDescription = if (set.completed) "Undo set" else "Complete set",
                    tint = if (set.completed) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Secondary controls: optional RIR and delete.
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Spacer(Modifier.width(34.dp))
            if (showRir) {
                NumberStepper(
                    value = set.rir?.toString() ?: "",
                    onValueChange = { onRirChange(set.id, it) },
                    label = "RIR",
                    step = 1.0,
                    allowDecimal = false,
                    enabled = !set.completed,
                    modifier = Modifier.width(96.dp)
                )
            } else {
                TextButton(
                    onClick = { showRir = true },
                    modifier = Modifier.heightIn(min = 44.dp)
                ) { Text("+ RIR") }
            }
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = { onDeleteSet(set.id) },
                modifier = Modifier.size(44.dp)
            ) {
                Icon(Icons.Default.Delete, contentDescription = "Delete set")
            }
        }
    }
}

@Composable
private fun CueBanner(
    cue: ProgressionCue,
    unit: WeightUnit,
    onApply: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var askRoutine by remember { mutableStateOf(false) }

    val text = when (cue) {
        is ProgressionCue.AimForAnotherRep ->
            "You hit ${cue.setsAtTop}/${cue.totalSets} sets at the top of the range. " +
                "Aim for ${cue.targetReps} reps at ${Units.formatWeight(cue.weightKg, unit)}."

        is ProgressionCue.IncreaseWeight ->
            "All sets reached the top of the range. " +
                "Try ${Units.formatWeight(cue.suggestedWeightKg, unit)} next time."
    }

    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
    ) {
        Column(Modifier.padding(10.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { askRoutine = true }) { Text("Apply") }
                TextButton(onClick = onDismiss) { Text("Not now") }
            }
        }
    }

    if (askRoutine) {
        AlertDialog(
            onDismissRequest = { askRoutine = false },
            title = { Text("Apply this cue?") },
            text = {
                Text(
                    "Apply it to this session only, or also update the routine so the next " +
                        "workout starts from the new target?"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askRoutine = false
                    onApply(true)
                }) { Text("Update routine") }
            },
            dismissButton = {
                TextButton(onClick = {
                    askRoutine = false
                    onApply(false)
                }) { Text("This session only") }
            }
        )
    }
}

@Composable
private fun AddExerciseDialog(
    exercises: List<ExerciseEntity>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add exercise") },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                items(exercises, key = { it.id }) { exercise ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable { onPick(exercise.id) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(exercise.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                exercise.primaryMuscle.lowercase().replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun FinishDialog(
    structureChanged: Boolean,
    onConfirm: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    if (structureChanged) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Finish workout?") },
            text = {
                Text(
                    "You changed the exercises in this session. Save those changes to the " +
                        "routine, or keep the routine as it was?"
                )
            },
            confirmButton = {
                TextButton(onClick = { onConfirm(true) }) { Text("Update routine") }
            },
            dismissButton = {
                TextButton(onClick = { onConfirm(false) }) { Text("Keep routine") }
            }
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Finish workout?") },
            text = { Text("Your sets are saved. Finish and close this session?") },
            confirmButton = { TextButton(onClick = { onConfirm(false) }) { Text("Finish") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Keep logging") } }
        )
    }
}
