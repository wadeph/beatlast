package com.ironlog.app.ui.progress

import com.ironlog.app.domain.ExerciseSessionSnapshot
import com.ironlog.app.domain.MuscleGroup
import com.ironlog.app.domain.SetSnapshot

/**
 * One activity bar on the Progress tab.
 *
 * Each activity (exercise) appears only once in the list. Its dated workout entries are not
 * listed as separate bars; they are shown only inside the activity after tapping its bar.
 */
data class FinishedExerciseEntry(
    /** Unique id for this activity bar (derived from exerciseId). */
    val entryId: String,
    /** Session id of the most recent entry for reference. */
    val sessionId: String,
    val exerciseId: String,
    val exerciseName: String,
    val muscle: MuscleGroup,
    /** Timestamp of the most recent entry for this activity. */
    val startedAt: Long,
    /** Working sets of the most recent entry, used as a preview on the bar. */
    val workingSets: List<SetSnapshot>,
    /** Number of logged entries inside this activity. */
    val sessionCount: Int
) {
    val roundCount: Int get() = workingSets.size
}

/**
 * Builds one unique activity bar per exercise, ordered by most recently trained first.
 *
 * Multiple sessions of the same exercise collapse into a single bar carrying
 * [FinishedExerciseEntry.sessionCount] entries; each bar is keyed by activity, never by session.
 */
fun buildFinishedEntries(snapshots: List<ExerciseSessionSnapshot>): List<FinishedExerciseEntry> =
    snapshots
        .filter { !it.skipped && it.workingSets.isNotEmpty() }
        .groupBy { it.exerciseId }
        .map { (exerciseId, entries) ->
            val latest = entries.maxByOrNull { it.sessionStartedAt } ?: entries.first()
            FinishedExerciseEntry(
                entryId = "activity:$exerciseId",
                sessionId = latest.sessionId,
                exerciseId = exerciseId,
                exerciseName = latest.exerciseName,
                muscle = latest.muscle,
                startedAt = latest.sessionStartedAt,
                workingSets = latest.workingSets.sortedBy { it.position },
                sessionCount = entries.size
            )
        }
        .sortedByDescending { it.startedAt }
