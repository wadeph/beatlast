package com.ironlog.app.ui.progress

import com.ironlog.app.domain.ExerciseSessionSnapshot
import com.ironlog.app.domain.MuscleGroup
import com.ironlog.app.domain.SetSnapshot

/** One finished exercise entry at the top of the Progress tab. */
data class FinishedExerciseEntry(
    /**
     * Unique id for this list row.
     *
     * A session imported from the routine-based versions can hold several exercises that
     * share one session id, so the row key must not be the session id alone.
     */
    val entryId: String,
    val sessionId: String,
    val exerciseId: String,
    val exerciseName: String,
    val muscle: MuscleGroup,
    val startedAt: Long,
    val workingSets: List<SetSnapshot>
) {
    val roundCount: Int get() = workingSets.size
}

/**
 * Turns finished-session snapshots into Progress rows, newest first.
 *
 * Each exercise inside a session becomes its own row. [FinishedExerciseEntry.entryId] is
 * unique even when several rows come from the same session.
 */
fun buildFinishedEntries(snapshots: List<ExerciseSessionSnapshot>): List<FinishedExerciseEntry> =
    snapshots
        .filter { !it.skipped && it.workingSets.isNotEmpty() }
        .sortedByDescending { it.sessionStartedAt }
        .mapIndexed { index, snapshot ->
            FinishedExerciseEntry(
                entryId = "${snapshot.sessionId}:${snapshot.exerciseId}:$index",
                sessionId = snapshot.sessionId,
                exerciseId = snapshot.exerciseId,
                exerciseName = snapshot.exerciseName,
                muscle = snapshot.muscle,
                startedAt = snapshot.sessionStartedAt,
                workingSets = snapshot.workingSets.sortedBy { it.position }
            )
        }
