package com.ironlog.app.ui.train

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.ironlog.app.data.db.RoutineEntity
import com.ironlog.app.data.db.SessionEntity
import com.ironlog.app.sync.SyncState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TrainScreen(
    state: TrainUiState,
    onResume: (String) -> Unit,
    onStartRoutine: (String) -> Unit,
    onStartEmpty: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("EEE d MMM, HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Resume workout gets the most prominent position whenever a session is running.
        state.inProgress?.let { session ->
            item {
                ResumeCard(session = session, onResume = { onResume(session.id) })
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Routines", style = MaterialTheme.typography.titleLarge)
                SyncBadge(state.syncState, onClick = onOpenSettings)
            }
        }

        if (state.routines.isEmpty()) {
            item {
                Text(
                    "No routines yet. Create one in the Routines tab.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(state.routines, key = { it.id }) { routine ->
            RoutineCard(
                routine = routine,
                enabled = state.inProgress == null,
                onStart = { onStartRoutine(routine.id) }
            )
        }

        item {
            OutlinedButton(
                onClick = onStartEmpty,
                enabled = state.inProgress == null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            ) { Text("Start an empty workout") }
        }

        if (state.recentSessions.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                Text("Recent workouts", style = MaterialTheme.typography.titleMedium)
            }
            items(state.recentSessions, key = { it.id }) { session ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(session.routineName, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            formatter.format(Date(session.startedAt)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResumeCard(session: SessionEntity, onResume: () -> Unit) {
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
            text = session.routineName,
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
private fun RoutineCard(
    routine: RoutineEntity,
    enabled: Boolean,
    onStart: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onStart)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(routine.name, style = MaterialTheme.typography.titleMedium)
                if (routine.notes.isNotBlank()) {
                    Text(
                        routine.notes,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = if (enabled) "Start" else "Session running",
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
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
