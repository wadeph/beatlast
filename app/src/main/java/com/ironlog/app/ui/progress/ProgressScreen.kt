package com.ironlog.app.ui.progress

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ironlog.app.domain.HistoryEntry
import com.ironlog.app.domain.MuscleGroup
import com.ironlog.app.domain.MuscleVolume
import com.ironlog.app.domain.Units
import com.ironlog.app.domain.WeightUnit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProgressScreen(
    state: ProgressUiState,
    onSelectExercise: (String) -> Unit,
    onSelectMuscle: (MuscleGroup?) -> Unit,
    onChangeWeek: (Int) -> Unit
) {
    val formatter = remember { SimpleDateFormat("EEE d MMM yyyy", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("Progress", style = MaterialTheme.typography.titleLarge) }

        // ---------------------------------------------------------- weekly volume
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Weekly working sets", style = MaterialTheme.typography.titleMedium)
                        Row {
                            TextButton(onClick = { onChangeWeek(-1) }) { Text("‹") }
                            TextButton(onClick = { onChangeWeek(1) }) { Text("›") }
                        }
                    }
                    state.weekly?.let { weekly ->
                        Text(
                            text = "Week of ${weekly.weekStart} · ${weekly.totalWorkingSets} working sets",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        if (weekly.muscles.isEmpty()) {
                            Text(
                                "No working sets logged this week.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            val max = weekly.muscles.maxOf { it.workingSets }.coerceAtLeast(1)
                            weekly.muscles.forEach { muscleVolume ->
                                MuscleBar(
                                    volume = muscleVolume,
                                    max = max,
                                    selected = state.selectedMuscle == muscleVolume.muscle,
                                    onClick = {
                                        onSelectMuscle(
                                            if (state.selectedMuscle == muscleVolume.muscle) null
                                            else muscleVolume.muscle
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Tapping a muscle shows which exercises contributed.
        state.selectedMuscleDetail?.let { detail ->
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            "${detail.muscle.label} — ${detail.workingSets} working sets",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(8.dp))
                        detail.exercises.forEach { contribution ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(contribution.exerciseName)
                                Text("${contribution.workingSets} sets")
                            }
                        }
                    }
                }
            }
        }

        // ---------------------------------------------------------- exercise history
        item {
            Text("Exercise history", style = MaterialTheme.typography.titleMedium)
        }

        item {
            ExercisePicker(
                exercises = state.exercises.map { it.id to it.name },
                selectedId = state.selectedExerciseId,
                onSelect = onSelectExercise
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
        }

        items(state.history, key = { it.sessionId }) { entry ->
            HistoryCard(entry = entry, unit = state.unit, formatter = formatter)
        }
    }
}

@Composable
private fun MuscleBar(
    volume: MuscleVolume,
    max: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val fraction = (volume.workingSets.toFloat() / max.toFloat()).coerceIn(0f, 1f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                volume.muscle.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
            )
            Text("${volume.workingSets}", style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(5.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(10.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(5.dp))
            )
        }
    }
}

@Composable
private fun ExercisePicker(
    exercises: List<Pair<String, String>>,
    selectedId: String?,
    onSelect: (String) -> Unit
) {
    LazyColumn(modifier = Modifier.heightIn(max = 180.dp)) {
        items(exercises, key = { it.first }) { (id, name) ->
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (id == selectedId) FontWeight.Bold else FontWeight.Normal,
                color = if (id == selectedId) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clickable { onSelect(id) }
                    .padding(vertical = 10.dp)
            )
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
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.width(28.dp)
                    )
                    Text(
                        text = "${Units.formatWeightValue(set.weightKg, unit)} ${unit.label} × ${set.reps}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    set.rir?.let {
                        Text(
                            text = "  RIR $it",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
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
