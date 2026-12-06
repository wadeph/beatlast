package com.ironlog.app.domain

import kotlin.math.abs

/**
 * Optional progression cue for one exercise.
 *
 * The rule works on the last finished session for that exercise:
 *  - every programmed working set was completed at the same weight and reached [repMax]
 *    -> suggest adding the chosen increment
 *  - at least one set reached [repMax] but not all of them
 *    -> suggest aiming for one more rep on the sets that fell short
 */
sealed class ProgressionCue {

    abstract val weightKg: Double

    data class AimForAnotherRep(
        override val weightKg: Double,
        val targetReps: Int,
        val setsAtTop: Int,
        val totalSets: Int
    ) : ProgressionCue()

    data class IncreaseWeight(
        override val weightKg: Double,
        val suggestedWeightKg: Double
    ) : ProgressionCue()
}

object Progression {

    private const val WEIGHT_EPSILON = 0.01

    /**
     * @param programmedSets number of working sets in the routine
     * @param repMin lower bound of the target rep range
     * @param repMax upper bound of the target rep range
     * @param incrementKg the lifter's chosen increment, already in kg
     * @param lastSession the most recent finished session for this exercise
     */
    fun evaluate(
        programmedSets: Int,
        repMin: Int,
        repMax: Int,
        incrementKg: Double,
        lastSession: ExerciseSessionSnapshot?
    ): ProgressionCue? {
        if (lastSession == null || lastSession.skipped) return null
        val working = lastSession.workingSets
        if (working.isEmpty() || programmedSets <= 0 || repMax < repMin) return null

        // Only consider sets performed at the heaviest weight of that session, which is
        // the weight the lifter is currently working at.
        val topWeight = working.maxOf { it.weightKg }
        val atTopWeight = working.filter { abs(it.weightKg - topWeight) <= WEIGHT_EPSILON }
        if (atTopWeight.isEmpty()) return null

        val setsAtTop = atTopWeight.count { it.reps >= repMax }
        val allProgrammedLogged = atTopWeight.size >= programmedSets

        return when {
            allProgrammedLogged && setsAtTop >= programmedSets ->
                ProgressionCue.IncreaseWeight(
                    weightKg = topWeight,
                    suggestedWeightKg = topWeight + incrementKg
                )

            setsAtTop in 1 until programmedSets -> {
                val lowest = atTopWeight.minOf { it.reps }
                ProgressionCue.AimForAnotherRep(
                    weightKg = topWeight,
                    targetReps = lowest + 1,
                    setsAtTop = setsAtTop,
                    totalSets = atTopWeight.size
                )
            }

            else -> null
        }
    }
}
