package com.ironlog.app

import android.app.Application
import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.ironlog.app.data.WorkoutRepository
import com.ironlog.app.data.db.IronLogDatabase
import com.ironlog.app.sync.DriveBackend
import com.ironlog.app.sync.LocalSyncStore
import com.ironlog.app.sync.SimulatedDriveBackend
import com.ironlog.app.sync.SyncCoordinator
import com.ironlog.app.sync.drive.GoogleDriveBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Application container. Deliberately hand-rolled rather than a DI framework: the graph is
 * small and explicit wiring keeps the build fast.
 */
class IronLogApp : Application() {

    lateinit var container: AppContainer
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        scope.launch {
            container.repository.seedIfNeeded()
            // A session may still be running from before the process was killed; nothing to
            // restore beyond what Room already holds, but make sure prefs exist.
            container.repository.prefs()
        }
        SyncScheduler.schedulePeriodic(this)
    }
}

class AppContainer(private val context: Context) {

    val database: IronLogDatabase by lazy { IronLogDatabase.get(context) }

    /** Stable per-installation id used to make revisions globally unique. */
    val deviceId: String by lazy {
        val prefs = context.getSharedPreferences("ironlog-device", Context.MODE_PRIVATE)
        prefs.getString("device-id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("device-id", it).apply()
        }
    }

    val accountManager: GoogleAccountManager by lazy { GoogleAccountManager(context) }

    val syncStore: LocalSyncStore by lazy {
        LocalSyncStore(database, deviceId) { System.currentTimeMillis() }
    }

    val repository: WorkoutRepository by lazy {
        WorkoutRepository(database, syncStore, deviceId) { System.currentTimeMillis() }
    }

    /**
     * Drive backend for the current account.
     *
     * Returns null when sync is off or no account is connected, which keeps the app fully
     * usable offline. When [useSimulatedDrive] is set, a simulated backend is used instead of
     * contacting Google — this exists for diagnostics and tests and is always labelled as such
     * in the UI.
     */
    fun driveBackend(): DriveBackend? {
        if (useSimulatedDrive) return SimulatedDriveBackend.shared
        val account = accountManager.currentAccount() ?: return null
        return GoogleDriveBackend(context, account)
    }

    var useSimulatedDrive: Boolean
        get() = context.getSharedPreferences("ironlog-device", Context.MODE_PRIVATE)
            .getBoolean("simulated-drive", false)
        set(value) {
            context.getSharedPreferences("ironlog-device", Context.MODE_PRIVATE)
                .edit().putBoolean("simulated-drive", value).apply()
        }

    fun syncCoordinator(): SyncCoordinator? {
        val backend = driveBackend() ?: return null
        return SyncCoordinator(syncStore, backend, deviceId) { System.currentTimeMillis() }
    }
}

object SyncScheduler {

    private const val PERIODIC_NAME = "ironlog-sync-periodic"
    private const val ONESHOT_NAME = "ironlog-sync-now"

    fun schedulePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    /** Runs a sync as soon as connectivity allows. */
    fun syncNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            ONESHOT_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }
}
