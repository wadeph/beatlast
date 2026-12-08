package com.ironlog.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ironlog.app.AppContainer
import com.ironlog.app.SyncScheduler
import com.ironlog.app.data.BackupFile
import com.ironlog.app.data.WorkoutRepository
import com.ironlog.app.data.db.ConflictEntity
import com.ironlog.app.data.db.PrefsEntity
import com.ironlog.app.domain.Units
import com.ironlog.app.domain.WeightUnit
import com.ironlog.app.sync.ConflictPayload
import com.ironlog.app.sync.ConflictVersion
import com.ironlog.app.sync.SyncJson
import com.ironlog.app.sync.SyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ConflictView(
    val entity: ConflictEntity,
    val payload: ConflictPayload,
    val mine: ConflictVersion?,
    val theirs: ConflictVersion?,
    val description: String
)

data class SettingsUiState(
    val prefs: PrefsEntity = PrefsEntity(),
    val unit: WeightUnit = WeightUnit.KG,
    val accountEmail: String? = null,
    val syncState: SyncState = SyncState.DISABLED,
    val syncMessage: String = "",
    val pendingChanges: Int = 0,
    val backendName: String = "",
    val conflicts: List<ConflictView> = emptyList(),
    val simulatedDrive: Boolean = false,
    val message: String? = null,
    val deviceId: String = "",
    /** Package name and signing fingerprint Google Cloud matches an OAuth client against. */
    val packageName: String = "",
    val signingSha1: String? = null
)

class SettingsViewModel(
    private val repository: WorkoutRepository,
    private val container: AppContainer,
    private val requestBackgroundSync: () -> Unit
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState(deviceId = container.deviceId))
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observePrefs().collect { prefs -> applyPrefs(prefs) }
        }
        viewModelScope.launch {
            repository.observeUnresolvedConflicts().collect { conflicts ->
                _state.value = _state.value.copy(conflicts = conflicts.map { toView(it) })
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            // Reading the signature is a package-manager call; keep it off the main thread.
            val sha1 = container.accountManager.signingCertificateSha1()
            _state.value = _state.value.copy(
                packageName = container.accountManager.appPackageName(),
                signingSha1 = sha1
            )
        }
        refreshStatus()
    }

    private fun applyPrefs(prefs: PrefsEntity) {
        _state.value = _state.value.copy(
            prefs = prefs,
            unit = WeightUnit.fromName(prefs.unit),
            accountEmail = prefs.accountEmail,
            syncState = runCatching { SyncState.valueOf(prefs.lastSyncStatus) }
                .getOrDefault(SyncState.DISABLED),
            syncMessage = prefs.lastSyncMessage,
            simulatedDrive = container.useSimulatedDrive
        )
    }

    private fun toView(entity: ConflictEntity): ConflictView {
        val payload = SyncJson.json.decodeFromString(ConflictPayload.serializer(), entity.payloadJson)
        val mine = payload.versionFor(container.deviceId)
        val theirs = payload.versions.firstOrNull { it.deviceId != container.deviceId }
        val description = when (entity.collection) {
            "sets" -> "A set was changed on two devices"
            "routines" -> "A routine was changed on two devices"
            "exercises" -> "An exercise was changed on two devices"
            "sessions" -> "A workout was changed on two devices"
            "prefs" -> "Training preferences were changed on two devices"
            else -> "A record was changed on two devices"
        }
        return ConflictView(entity, payload, mine, theirs, description)
    }

    fun refreshStatus() {
        viewModelScope.launch {
            val prefs = repository.prefs()
            val coordinator = container.syncCoordinator()
            if (coordinator == null) {
                // No usable backend. Preserve a recorded failure (for example a rejected
                // sign-in) so its diagnosis is not overwritten with a bare "Not connected".
                val recorded = runCatching { SyncState.valueOf(prefs.lastSyncStatus) }
                    .getOrDefault(SyncState.NOT_CONNECTED)
                val state = when {
                    !prefs.syncEnabled -> SyncState.DISABLED
                    recorded == SyncState.NEEDS_RECONNECT || recorded == SyncState.ERROR -> recorded
                    else -> SyncState.NOT_CONNECTED
                }
                _state.value = _state.value.copy(
                    backendName = if (container.useSimulatedDrive) "Simulated Drive" else "",
                    syncState = state,
                    syncMessage = prefs.lastSyncMessage,
                    pendingChanges = 0
                )
                return@launch
            }
            val status = coordinator.status()
            _state.value = _state.value.copy(
                syncState = status.state,
                pendingChanges = status.pendingChanges,
                syncMessage = status.message,
                backendName = status.backendName
            )
        }
    }

    fun setUnit(unit: WeightUnit) {
        viewModelScope.launch { repository.setUnit(unit) }
    }

    fun setProgressionCue(enabled: Boolean) {
        viewModelScope.launch { repository.setProgressionCueEnabled(enabled) }
    }

    fun setDefaultIncrement(display: Double) {
        viewModelScope.launch {
            repository.setDefaultIncrementKg(Units.toKg(display, _state.value.unit))
        }
    }

    fun setDefaultRest(seconds: Int) {
        viewModelScope.launch { repository.setDefaultRestSeconds(seconds) }
    }

    fun setSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val prefs = repository.prefs()
            repository.savePrefsRaw(prefs.copy(syncEnabled = enabled))
            refreshStatus()
        }
    }

    /**
     * Applies the outcome of the Google sign-in activity.
     *
     * A failure must never be recorded as a successful connection, otherwise Settings claims
     * to be connected while no account is actually usable.
     */
    fun onSignInResult(result: com.ironlog.app.SignInResult) {
        viewModelScope.launch {
            val prefs = repository.prefs()
            when (result) {
                is com.ironlog.app.SignInResult.Connected -> {
                    repository.savePrefsRaw(
                        prefs.copy(
                            syncEnabled = true,
                            accountEmail = result.email,
                            lastSyncStatus = SyncState.PENDING.name,
                            lastSyncMessage = "Connected. First sync will run in the background."
                        )
                    )
                    container.accountManager.rememberEmail(result.email)
                    // An immediate pass brings existing Drive data down on a second device.
                    requestBackgroundSync()
                }

                is com.ironlog.app.SignInResult.Cancelled -> {
                    _state.value = _state.value.copy(
                        message = "Sign-in cancelled. No account was connected."
                    )
                }

                is com.ironlog.app.SignInResult.Failed -> {
                    repository.savePrefsRaw(
                        prefs.copy(
                            accountEmail = null,
                            lastSyncStatus = SyncState.NEEDS_RECONNECT.name,
                            lastSyncMessage = "${result.message} ${result.hint}"
                        )
                    )
                    container.accountManager.rememberEmail(null)
                    _state.value = _state.value.copy(
                        message = "${result.message}\n\n${result.hint}"
                    )
                }
            }
            refreshStatus()
        }
    }

    fun onAccountDisconnected() {
        viewModelScope.launch {
            container.accountManager.signOut()
            val prefs = repository.prefs()
            repository.savePrefsRaw(
                prefs.copy(
                    syncEnabled = false,
                    accountEmail = null,
                    lastSyncStatus = SyncState.DISABLED.name,
                    lastSyncMessage = "Sync turned off. Data stays on this device."
                )
            )
            refreshStatus()
        }
    }

    fun setSimulatedDrive(enabled: Boolean) {
        container.useSimulatedDrive = enabled
        _state.value = _state.value.copy(simulatedDrive = enabled)
        refreshStatus()
    }

    fun syncNow() {
        viewModelScope.launch {
            _state.value = _state.value.copy(syncState = SyncState.SYNCING)
            val coordinator = container.syncCoordinator()
            if (coordinator == null) {
                _state.value = _state.value.copy(
                    syncState = SyncState.NOT_CONNECTED,
                    message = "Connect a Google account first."
                )
                return@launch
            }
            try {
                val outcome = coordinator.syncOnce()
                val pending = coordinator.pendingChanges()
                val state = if (pending > 0) SyncState.PENDING else SyncState.UP_TO_DATE
                val message = buildString {
                    append("Pulled ${outcome.pulled}, pushed ${outcome.pushed}")
                    if (outcome.conflicts > 0) append(", ${outcome.conflicts} conflict(s) to review")
                    if (outcome.skippedWrite) append(" — kept existing Drive history")
                }
                coordinator.recordResult(state, message)
                _state.value = _state.value.copy(message = message)
            } catch (e: Exception) {
                val state = if (e is com.ironlog.app.sync.DriveNotAuthorizedException) {
                    SyncState.NEEDS_RECONNECT
                } else {
                    SyncState.ERROR
                }
                val prefs = repository.prefs()
                repository.savePrefsRaw(
                    prefs.copy(
                        lastSyncStatus = state.name,
                        lastSyncMessage = e.message ?: "Sync failed."
                    )
                )
                _state.value = _state.value.copy(message = e.message)
            }
            refreshStatus()
        }
    }

    fun resolveConflict(conflictId: String, keepDeviceId: String) {
        viewModelScope.launch {
            repository.resolveConflict(conflictId, keepDeviceId)
            _state.value = _state.value.copy(message = "Conflict resolved.")
            refreshStatus()
        }
    }

    suspend fun exportBackup(): BackupFile = repository.exportBackup()

    /** Parses and applies a backup file, reporting the result through [state]. */
    fun importBackupJson(json: String) {
        viewModelScope.launch {
            val result = runCatching {
                val backup = SyncJson.json.decodeFromString(BackupFile.serializer(), json)
                require(backup.format == BackupFile.FORMAT) { "Unrecognised backup file." }
                repository.importBackup(backup)
            }
            _state.value = _state.value.copy(
                message = result.fold(
                    onSuccess = { "Imported $it record(s) from backup." },
                    onFailure = { "Import failed: ${it.message}" }
                )
            )
            refreshStatus()
        }
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }

    companion object {
        fun factory(
            repository: WorkoutRepository,
            container: AppContainer,
            requestBackgroundSync: () -> Unit
        ) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                SettingsViewModel(repository, container, requestBackgroundSync) as T
        }
    }
}
