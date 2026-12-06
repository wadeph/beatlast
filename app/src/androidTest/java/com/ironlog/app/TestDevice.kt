package com.ironlog.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ironlog.app.data.WorkoutRepository
import com.ironlog.app.data.db.IronLogDatabase
import com.ironlog.app.domain.SetType
import com.ironlog.app.domain.Units
import com.ironlog.app.domain.WeightUnit
import com.ironlog.app.sync.LocalSyncStore
import kotlinx.coroutines.runBlocking

/**
 * Builds a real Room database on the device for a simulated "phone".
 *
 * Each instance is a separate database file, which is how two devices are modelled in the
 * sync tests: independent local state, one shared Drive stand-in.
 */
class TestDevice(
    val name: String,
    deviceId: String,
    context: Context = ApplicationProvider.getApplicationContext(),
    private var clock: () -> Long = { System.currentTimeMillis() }
) {
    val db: IronLogDatabase = Room.inMemoryDatabaseBuilder(context, IronLogDatabase::class.java)
        .allowMainThreadQueries()
        .build()

    val syncStore = LocalSyncStore(db, deviceId, clock)

    val repository = WorkoutRepository(db, syncStore, deviceId, clock)

    fun setClock(clock: () -> Long) {
        this.clock = clock
    }

    fun close() = db.close()
}

/** Shared helpers for instrumented tests. */
object TestSupport {

    fun device(context: Context, name: String, deviceId: String): TestDevice =
        TestDevice(name, deviceId, context)

    /** Fills in a bench-press style session and returns the session id. */
    fun logBenchSession(
        device: TestDevice,
        weights: List<Double>,
        reps: List<Int>,
        finish: Boolean = true
    ): String = runBlocking {
        val sessionId = device.repository.startSessionFromRoutine("seed:routine-push")
        val exercises = device.repository.sessionExercises(sessionId)
        val bench = exercises.first { it.exerciseId == "builtin:bench-press" }
        val sets = device.repository.sessionSets(sessionId).filter { it.sessionExerciseId == bench.id }
        sets.forEachIndexed { index, set ->
            device.repository.updateSetValues(
                set.id,
                weights.getOrElse(index) { weights.last() },
                reps.getOrElse(index) { reps.last() },
                null
            )
            device.repository.completeSet(set.id)
        }
        if (finish) device.repository.finishSession(sessionId)
        sessionId
    }
}
