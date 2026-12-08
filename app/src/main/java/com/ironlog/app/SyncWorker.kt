package com.ironlog.app

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ironlog.app.sync.DriveNotAuthorizedException
import com.ironlog.app.sync.DriveUnavailableException
import com.ironlog.app.sync.SyncDiagnostics
import com.ironlog.app.sync.SyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Background sync. Runs when connectivity is available, either on the periodic schedule or
 * when the user taps "Sync now".
 *
 * All writes already happened locally when the user logged them; this worker only reconciles
 * with Drive.
 */
class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext as? IronLogApp
            ?: return@withContext Result.failure()
        val container = app.container
        val repository = container.repository
        val prefs = repository.prefs()

        if (!prefs.syncEnabled) {
            // Sync is optional; nothing to do while it is off.
            return@withContext Result.success()
        }

        val coordinator = container.syncCoordinator()
        if (coordinator == null) {
            repository.savePrefsRaw(
                prefs.copy(
                    lastSyncStatus = SyncState.NOT_CONNECTED.name,
                    lastSyncMessage = "Connect a Google account to sync."
                )
            )
            return@withContext Result.success()
        }

        try {
            val outcome = coordinator.syncOnce()
            val pending = coordinator.pendingChanges()
            val state = if (pending > 0) SyncState.PENDING else SyncState.UP_TO_DATE
            val message = buildString {
                append("Pulled ${outcome.pulled}, pushed ${outcome.pushed}")
                if (outcome.conflicts > 0) append(", ${outcome.conflicts} conflict(s) need review")
                if (outcome.skippedWrite) append(" — pulled existing history without overwriting it")
            }
            coordinator.recordResult(state, message)
            Result.success()
        } catch (e: DriveNotAuthorizedException) {
            repository.savePrefsRaw(
                prefs.copy(
                    lastSyncStatus = SyncState.NEEDS_RECONNECT.name,
                    lastSyncMessage = "Reconnect your Google account to resume syncing. " +
                        SyncDiagnostics.describe(e)
                )
            )
            Result.retry()
        } catch (e: DriveUnavailableException) {
            val detail = SyncDiagnostics.describe(e)
            Log.w(TAG, "Drive unavailable: $detail", e)
            repository.savePrefsRaw(
                prefs.copy(
                    lastSyncStatus = SyncState.ERROR.name,
                    lastSyncMessage = detail
                )
            )
            Result.retry()
        } catch (e: Exception) {
            // A cancelled worker is not a sync failure; let WorkManager handle it.
            if (SyncDiagnostics.isCancellation(e)) throw e

            // Keep the exception type and cause chain: several real failures carry a null
            // message, and a bare "Sync failed." gives the user nothing to act on.
            val detail = SyncDiagnostics.describe(e)
            Log.w(TAG, "Sync failed: $detail", e)
            repository.savePrefsRaw(
                prefs.copy(
                    lastSyncStatus = SyncState.ERROR.name,
                    lastSyncMessage = detail
                )
            )
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_NOW = "ironlog-sync-now"
        private const val TAG = "IronLogSync"
    }
}
