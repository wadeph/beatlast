package com.ironlog.app.ui.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ironlog.app.SignInResult
import com.ironlog.app.domain.Units
import com.ironlog.app.domain.WeightUnit
import com.ironlog.app.sync.ConflictVersion
import com.ironlog.app.sync.SyncJson
import com.ironlog.app.sync.SyncState
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The **Me** tab: training profile first, then every setting.
 *
 * Settings used to sit behind a top-bar gear. Moving them here puts account, sync and units
 * next to the numbers they describe, and frees the top bar.
 */
@Composable
fun ProfileScreen(
    state: ProfileUiState,
    signInIntentProvider: () -> android.content.Intent,
    signInResultOf: (android.content.Intent?) -> SignInResult,
    onSignInResult: (SignInResult) -> Unit,
    onUnitChange: (WeightUnit) -> Unit,
    onProgressionCueChange: (Boolean) -> Unit,
    onSyncEnabledChange: (Boolean) -> Unit,
    onAccountDisconnected: () -> Unit,
    onSyncNow: () -> Unit,
    onResolveConflict: (String, String) -> Unit,
    onSimulatedDriveChange: (Boolean) -> Unit,
    exportBackupJson: suspend () -> String,
    onImport: (String) -> Unit,
    onMessageShown: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var pendingExport by remember { mutableStateOf<String?>(null) }
    val formatter = remember { SimpleDateFormat("d MMM yyyy HH:mm", Locale.getDefault()) }

    val signInLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        // The outcome is passed through unchanged so a failure reaches the user with its
        // reason, instead of silently leaving the status at "Not connected".
        onSignInResult(signInResultOf(result.data))
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val json = pendingExport
        if (uri != null && json != null) {
            scope.launch {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                    }
                }
                pendingExport = null
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.readBytes().toString(Charsets.UTF_8)
                    }
                }.getOrNull()
                if (json != null) onImport(json)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ---------------------------------------------------------- profile
        item { ProfileHeader(state = state, formatter = formatter) }

        item { TrainingTotals(state = state) }

        // ---------------------------------------------------------- units
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text("Units", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Recorded weights are stored in kilograms. Switching units only changes " +
                            "what is displayed.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WeightUnit.entries.forEach { unit ->
                            val selected = state.unit == unit
                            if (selected) {
                                Button(
                                    onClick = { onUnitChange(unit) },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) { Text(unit.label) }
                            } else {
                                OutlinedButton(
                                    onClick = { onUnitChange(unit) },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) { Text(unit.label) }
                            }
                        }
                    }
                }
            }
        }

        // ---------------------------------------------------------- progression cue
        item {
            Card(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Progression cue", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Suggest another rep or a weight increase when you reach the top of " +
                                "your rep range. You decide whether to apply it.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.prefs.progressionCueEnabled,
                        onCheckedChange = onProgressionCueChange
                    )
                }
            }
        }

        // ---------------------------------------------------------- Google Drive sync
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text("Google Drive sync", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Optional. The app works fully offline; sync only runs when you turn it on.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Enable sync", modifier = Modifier.weight(1f))
                        Switch(
                            checked = state.prefs.syncEnabled,
                            onCheckedChange = onSyncEnabledChange,
                            modifier = Modifier.testTag("sync-toggle")
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Status: " + when (state.syncState) {
                            SyncState.DISABLED -> "Off"
                            SyncState.NOT_CONNECTED -> "Not connected"
                            SyncState.SYNCING -> "Syncing…"
                            SyncState.UP_TO_DATE -> "Up to date"
                            SyncState.PENDING -> "Changes pending"
                            SyncState.NEEDS_RECONNECT -> "Reconnect required"
                            SyncState.ERROR -> "Error"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("sync-status")
                    )
                    if (state.syncMessage.isNotBlank()) {
                        val isFailure = state.syncState == SyncState.NEEDS_RECONNECT ||
                            state.syncState == SyncState.ERROR
                        Text(
                            state.syncMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isFailure) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("sync-message")
                        )
                    }
                    Text(
                        text = state.prefs.lastSyncAt?.let {
                            "Last successful sync: ${formatter.format(Date(it))}"
                        } ?: "Last successful sync: never",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("last-sync")
                    )
                    if (state.pendingChanges > 0) {
                        Text(
                            "${state.pendingChanges} local change(s) waiting to sync",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    if (state.backendName.isNotBlank()) {
                        Text(
                            "Backend: ${state.backendName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    if (state.accountEmail.isNullOrBlank()) {
                        Button(
                            onClick = { signInLauncher.launch(signInIntentProvider()) },
                            enabled = state.prefs.syncEnabled,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        ) { Text("Connect Google account") }
                        Text(
                            "Grants access only to this app's own hidden folder in Drive.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text("Connected as ${state.accountEmail}")
                        OutlinedButton(
                            onClick = onAccountDisconnected,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) { Text("Disconnect") }
                    }

                    // The exact pair Google Cloud matches an Android OAuth client against,
                    // read from the installed APK so it is right even after re-signing.
                    if (state.packageName.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "OAuth client details",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "Package: ${state.packageName}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.testTag("oauth-package")
                        )
                        val sha1 = state.signingSha1
                        if (sha1 == null) {
                            Text(
                                "SHA-1: unavailable on this device",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("oauth-sha1")
                            )
                        } else {
                            Text(
                                "SHA-1: $sha1",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.testTag("oauth-sha1")
                            )
                            TextButton(
                                onClick = { clipboard.setText(AnnotatedString(sha1)) },
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) { Text("Copy SHA-1") }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onSyncNow,
                        enabled = state.prefs.syncEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("sync-now")
                    ) { Text("Sync now") }
                }
            }
        }

        // ---------------------------------------------------------- conflicts
        if (state.conflicts.isNotEmpty()) {
            item {
                Text(
                    "Conflicts (${state.conflicts.size})",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            items(state.conflicts, key = { it.entity.id }) { conflict ->
                ConflictCard(conflict = conflict, onResolve = onResolveConflict, unit = state.unit)
            }
        }

        // ---------------------------------------------------------- backup
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text("Manual backup", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Keep a separate copy of your training history as a JSON file.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                // Build the JSON first, then hand it to the file picker.
                                scope.launch {
                                    val json = exportBackupJson()
                                    pendingExport = json
                                    exportLauncher.launch("ironlog-backup.json")
                                }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text("Export") }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text("Import") }
                    }
                }
            }
        }

        // ---------------------------------------------------------- diagnostics
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text("Diagnostics", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Device id: ${state.deviceId.take(8)}…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Use simulated Drive")
                            Text(
                                "Routes sync to an in-memory stand-in instead of Google. For " +
                                    "testing only; no Google account is contacted.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.simulatedDrive,
                            onCheckedChange = onSimulatedDriveChange
                        )
                    }
                }
            }
        }

        state.message?.let { message ->
            item {
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(message, modifier = Modifier.weight(1f))
                        TextButton(onClick = onMessageShown) { Text("Dismiss") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileHeader(
    state: ProfileUiState,
    formatter: SimpleDateFormat
) {
    // Without a connected account the profile is local; say so rather than implying a login.
    val email = state.accountEmail
    val initial = (email?.firstOrNull() ?: 'L').uppercaseChar()

    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initial.toString(),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Spacer(Modifier.size(14.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    text = email ?: "Local profile",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.testTag("profile-identity")
                )
                Text(
                    text = if (email == null) {
                        "Training data stays on this device until you connect Google Drive."
                    } else {
                        "Synced with Google Drive"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val last = state.summary.lastWorkoutAt
                if (last != null) {
                    Text(
                        text = "Last workout ${formatter.format(Date(last))}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun TrainingTotals(state: ProfileUiState) {
    val summary = state.summary
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("Training totals", style = MaterialTheme.typography.titleMedium)
            if (!state.summaryLoaded) {
                Text(
                    "Loading…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }
            if (!summary.hasTraining) {
                Text(
                    "No finished exercises yet. Finish one on the Train tab and these totals fill in.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("profile-empty")
                )
                return@Column
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatTile(
                    value = summary.finishedWorkouts.toString(),
                    label = "exercises",
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    value = summary.trainingDays.toString(),
                    label = "days",
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    value = summary.workingSets.toString(),
                    label = "working sets",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatTile(
                    value = summary.exercisesTrained.toString(),
                    label = "exercises",
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    value = Units.formatWeightValue(summary.totalVolumeKg, state.unit),
                    label = "volume (${state.unit.label})",
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    value = summary.topMuscle?.label ?: "—",
                    label = "top muscle",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(8.dp))
            Text(
                "Counts working sets only. Warm-ups, unfinished sets and skipped exercises are " +
                    "left out.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                MaterialTheme.shapes.medium
            )
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ConflictCard(
    conflict: ConflictView,
    onResolve: (String, String) -> Unit,
    unit: WeightUnit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(conflict.description, style = MaterialTheme.typography.titleMedium)
            Text(
                "Both versions were kept. Choose which one to keep.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))

            conflict.mine?.let { version ->
                VersionBlock(
                    title = "This device",
                    version = version,
                    unit = unit,
                    onKeep = { onResolve(conflict.entity.id, version.deviceId) }
                )
            }
            conflict.theirs?.let { version ->
                Spacer(Modifier.height(8.dp))
                VersionBlock(
                    title = "Other device",
                    version = version,
                    unit = unit,
                    onKeep = { onResolve(conflict.entity.id, version.deviceId) }
                )
            }
        }
    }
}

@Composable
private fun VersionBlock(
    title: String,
    version: ConflictVersion,
    unit: WeightUnit,
    onKeep: () -> Unit
) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Text(
            text = describe(version, unit),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = onKeep, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Keep this version")
        }
    }
}

private fun describe(version: ConflictVersion, unit: WeightUnit): String {
    if (version.deleted) return "Deleted on this device"
    val fields = version.payload
    val parts = mutableListOf<String>()
    (fields["weightKg"] as? kotlinx.serialization.json.JsonPrimitive)?.let {
        val kg = it.content.toDoubleOrNull()
        if (kg != null) parts += "${Units.formatWeightValue(kg, unit)} ${unit.label}"
    }
    (fields["reps"] as? kotlinx.serialization.json.JsonPrimitive)?.let {
        parts += "${it.content} reps"
    }
    (fields["name"] as? kotlinx.serialization.json.JsonPrimitive)?.let { parts += it.content }
    (fields["workingSets"] as? kotlinx.serialization.json.JsonPrimitive)?.let {
        parts += "${it.content} sets"
    }
    return if (parts.isEmpty()) SyncJson.json.encodeToString(
        kotlinx.serialization.json.JsonObject.serializer(),
        fields
    ) else parts.joinToString(" · ")
}
