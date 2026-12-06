package com.ironlog.app.ui.routines

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ironlog.app.data.RoutineItem
import com.ironlog.app.data.db.ExerciseEntity
import com.ironlog.app.data.db.RoutineEntity
import com.ironlog.app.domain.MuscleGroup
import com.ironlog.app.domain.Units
import com.ironlog.app.domain.WeightUnit
import com.ironlog.app.ui.components.NumberStepper

@Composable
fun RoutinesListScreen(
    state: RoutinesUiState,
    onOpen: (String) -> Unit,
    onCreate: (String) -> Unit
) {
    var showCreate by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Routines", style = MaterialTheme.typography.titleLarge)
            Button(
                onClick = { showCreate = true },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("New")
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(state.routines, key = { it.id }) { routine ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 68.dp)
                        .clickable { onOpen(routine.id) }
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(routine.name, style = MaterialTheme.typography.titleMedium)
                        if (routine.notes.isNotBlank()) {
                            Text(
                                routine.notes,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("New routine") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onCreate(name.ifBlank { "New routine" })
                    name = ""
                    showCreate = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutineDetailScreen(
    state: RoutinesUiState,
    onBack: () -> Unit,
    onRename: (RoutineEntity, String) -> Unit,
    onDelete: (RoutineEntity) -> Unit,
    onAddExercise: (String) -> Unit,
    onUpdateItem: (RoutineItem, Int?, Int?, Int?, Int?, Double?) -> Unit,
    onRemoveItem: (RoutineItem) -> Unit,
    onMoveItem: (RoutineItem, Int) -> Unit,
    onCreateExercise: (String, MuscleGroup, Boolean) -> Unit
) {
    val detail = state.detail
    var showAdd by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showNewExercise by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(detail?.routine?.name ?: "Routine") },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text("Back") }
                },
                actions = {
                    TextButton(onClick = { showRename = true }) { Text("Rename") }
                    TextButton(onClick = {
                        detail?.routine?.let { onDelete(it) }
                        onBack()
                    }) { Text("Delete") }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(detail?.items.orEmpty(), key = { it.routineExercise.id }) { item ->
                RoutineExerciseCard(
                    item = item,
                    unit = state.unit,
                    onUpdate = onUpdateItem,
                    onRemove = { onRemoveItem(item) },
                    onMoveUp = { onMoveItem(item, -1) },
                    onMoveDown = { onMoveItem(item, 1) }
                )
            }

            item {
                OutlinedButton(
                    onClick = { showAdd = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Add exercise")
                }
            }
        }
    }

    if (showAdd && detail != null) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add exercise") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    item {
                        TextButton(
                            onClick = { showNewExercise = true },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("+ Create a custom exercise") }
                    }
                    items(state.exercises, key = { it.id }) { exercise ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable {
                                    onAddExercise(exercise.id)
                                    showAdd = false
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            Column {
                                Text(exercise.name, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    MuscleGroup.fromName(exercise.primaryMuscle).label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }

    if (showNewExercise) {
        NewExerciseDialog(
            onCreate = { name, muscle, bodyweight ->
                onCreateExercise(name, muscle, bodyweight)
                showNewExercise = false
                showAdd = false
            },
            onDismiss = { showNewExercise = false }
        )
    }

    if (showRename && detail != null) {
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("Rename routine") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newName.isNotBlank()) onRename(detail.routine, newName)
                    newName = ""
                    showRename = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun RoutineExerciseCard(
    item: RoutineItem,
    unit: WeightUnit,
    onUpdate: (RoutineItem, Int?, Int?, Int?, Int?, Double?) -> Unit,
    onRemove: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val re = item.routineExercise
    var expanded by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        item.exercise?.name ?: "Unknown exercise",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        "${re.workingSets} × ${re.repMin}–${re.repMax} · rest ${re.restSeconds}s · " +
                            "+${Units.formatWeightValue(re.incrementKg, unit)} ${unit.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    item.exercise?.let {
                        Text(
                            MuscleGroup.fromName(it.primaryMuscle).label +
                                if (it.isBodyweight) " · bodyweight" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onMoveUp) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move up")
                }
                IconButton(onClick = onMoveDown) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move down")
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove")
                }
            }

            TextButton(
                onClick = { expanded = !expanded },
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text(if (expanded) "Hide settings" else "Edit sets, reps, rest") }

            if (expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberStepper(
                        value = re.workingSets.toString(),
                        onValueChange = { onUpdate(item, it.toIntOrNull(), null, null, null, null) },
                        label = "working sets",
                        step = 1.0,
                        allowDecimal = false
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberStepper(
                            value = re.repMin.toString(),
                            onValueChange = { onUpdate(item, null, it.toIntOrNull(), null, null, null) },
                            label = "min reps",
                            step = 1.0,
                            allowDecimal = false
                        )
                        NumberStepper(
                            value = re.repMax.toString(),
                            onValueChange = { onUpdate(item, null, null, it.toIntOrNull(), null, null) },
                            label = "max reps",
                            step = 1.0,
                            allowDecimal = false
                        )
                    }
                    NumberStepper(
                        value = re.restSeconds.toString(),
                        onValueChange = { onUpdate(item, null, null, null, it.toIntOrNull(), null) },
                        label = "rest (s)",
                        step = 15.0,
                        allowDecimal = false
                    )
                    NumberStepper(
                        value = Units.formatWeightValue(re.incrementKg, unit),
                        onValueChange = {
                            val display = it.toDoubleOrNull()
                            if (display != null) {
                                onUpdate(item, null, null, null, null, Units.toKg(display, unit))
                            }
                        },
                        label = "increment (${unit.label})",
                        step = if (unit == WeightUnit.KG) 0.5 else 1.0
                    )
                }
            }
        }
    }
}

@Composable
private fun NewExerciseDialog(
    onCreate: (String, MuscleGroup, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var muscle by remember { mutableStateOf(MuscleGroup.CHEST) }
    var bodyweight by remember { mutableStateOf(false) }
    var showMuscles by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom exercise") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true
                )
                OutlinedButton(
                    onClick = { showMuscles = !showMuscles },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text("Primary muscle: ${muscle.label}") }
                if (showMuscles) {
                    LazyColumn(modifier = Modifier.heightIn(max = 200.dp)) {
                        items(MuscleGroup.entries.toList()) { option ->
                            Text(
                                text = option.label,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        muscle = option
                                        showMuscles = false
                                    }
                                    .padding(vertical = 12.dp)
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = bodyweight, onCheckedChange = { bodyweight = it })
                    Text("Bodyweight exercise")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onCreate(name, muscle, bodyweight) },
                enabled = name.isNotBlank()
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
