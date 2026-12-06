package com.ironlog.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ExerciseEntity::class,
        RoutineEntity::class,
        RoutineExerciseEntity::class,
        SessionEntity::class,
        SessionExerciseEntity::class,
        SetEntity::class,
        PrefsEntity::class,
        ConflictEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class IronLogDatabase : RoomDatabase() {

    abstract fun exerciseDao(): ExerciseDao
    abstract fun routineDao(): RoutineDao
    abstract fun routineExerciseDao(): RoutineExerciseDao
    abstract fun sessionDao(): SessionDao
    abstract fun sessionExerciseDao(): SessionExerciseDao
    abstract fun setDao(): SetDao
    abstract fun prefsDao(): PrefsDao
    abstract fun conflictDao(): ConflictDao

    companion object {
        const val NAME = "ironlog.db"

        @Volatile
        private var instance: IronLogDatabase? = null

        fun get(context: Context): IronLogDatabase =
            instance ?: synchronized(this) {
                instance ?: build(context.applicationContext).also { instance = it }
            }

        private fun build(context: Context): IronLogDatabase =
            Room.databaseBuilder(context, IronLogDatabase::class.java, NAME)
                // Foreign keys are enforced so orphan sets cannot survive a session delete.
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()

        /** Test hook: point the singleton at an in-memory database. */
        fun overrideForTest(database: IronLogDatabase?) {
            instance = database
        }
    }
}
