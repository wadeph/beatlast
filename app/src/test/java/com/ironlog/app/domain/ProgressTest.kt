package com.ironlog.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ProgressTest {

    private val zone: ZoneId = ZoneId.of("UTC")

    private fun millis(date: LocalDate): Long =
        date.atStartOfDay(zone).toInstant().toEpochMilli()

    private fun set(
        position: Int,
        weightKg: Double,
        reps: Int,
        type: SetType = SetType.WORKING,
        completed: Boolean = true
    ) = SetSnapshot("s$position", position, type, weightKg, reps, null, completed)

    private fun snapshot(
        sessionId: String,
        date: LocalDate,
        exerciseId: String = "bench",
        name: String = "Bench Press",
        muscle: MuscleGroup = MuscleGroup.CHEST,
        skipped: Boolean = false,
        sets: List<SetSnapshot>
    ) = ExerciseSessionSnapshot(
        sessionId = sessionId,
        sessionStartedAt = millis(date),
        exerciseId = exerciseId,
        exerciseName = name,
        muscle = muscle,
        skipped = skipped,
        sets = sets
    )

    // ------------------------------------------------------------ weekly volume

    @Test
    fun `warm-ups are excluded from weekly volume`() {
        val monday = LocalDate.of(2026, 3, 2)
        val data = listOf(
            snapshot(
                "a", monday,
                sets = listOf(
                    set(0, 40.0, 12, SetType.WARMUP),
                    set(1, 60.0, 8, SetType.WARMUP),
                    set(2, 80.0, 10),
                    set(3, 80.0, 9),
                    set(4, 80.0, 8)
                )
            )
        )
        val volume = Progress.weeklyVolume(data, millis(monday), zone)
        assertEquals(3, volume.totalWorkingSets)
        assertEquals(3, volume.muscles.first().workingSets)
    }

    @Test
    fun `incomplete sets are excluded`() {
        val monday = LocalDate.of(2026, 3, 2)
        val data = listOf(
            snapshot(
                "a", monday,
                sets = listOf(set(0, 80.0, 10), set(1, 80.0, 10, completed = false))
            )
        )
        val volume = Progress.weeklyVolume(data, millis(monday), zone)
        assertEquals(1, volume.totalWorkingSets)
    }

    @Test
    fun `skipped exercises are excluded`() {
        val monday = LocalDate.of(2026, 3, 2)
        val data = listOf(
            snapshot("a", monday, skipped = true, sets = listOf(set(0, 80.0, 10)))
        )
        assertEquals(0, Progress.weeklyVolume(data, millis(monday), zone).totalWorkingSets)
    }

    @Test
    fun `volume groups by primary muscle and lists contributing exercises`() {
        val monday = LocalDate.of(2026, 3, 2)
        val data = listOf(
            snapshot("a", monday, sets = listOf(set(0, 80.0, 10), set(1, 80.0, 10))),
            snapshot(
                "b", monday, exerciseId = "ohp", name = "Overhead Press",
                muscle = MuscleGroup.SHOULDERS, sets = listOf(set(0, 50.0, 10))
            ),
            snapshot(
                "c", monday, exerciseId = "incline", name = "Incline Press",
                muscle = MuscleGroup.CHEST, sets = listOf(set(0, 60.0, 12))
            )
        )
        val volume = Progress.weeklyVolume(data, millis(monday), zone)
        val chest = volume.muscles.first { it.muscle == MuscleGroup.CHEST }
        assertEquals(3, chest.workingSets)
        assertEquals(2, chest.exercises.size)
        // Tapping a muscle shows which exercises contributed, biggest contributor first.
        assertEquals("Bench Press", chest.exercises.first().exerciseName)
        assertEquals(2, chest.exercises.first().workingSets)

        val shoulders = volume.muscles.first { it.muscle == MuscleGroup.SHOULDERS }
        assertEquals(1, shoulders.workingSets)
    }

    @Test
    fun `sessions outside the week are excluded`() {
        val monday = LocalDate.of(2026, 3, 2)
        val previousWeek = monday.minusWeeks(1)
        val nextWeek = monday.plusWeeks(1)
        val data = listOf(
            snapshot("a", monday, sets = listOf(set(0, 80.0, 10))),
            snapshot("b", previousWeek, sets = listOf(set(0, 80.0, 10))),
            snapshot("c", nextWeek, sets = listOf(set(0, 80.0, 10)))
        )
        assertEquals(1, Progress.weeklyVolume(data, millis(monday), zone).totalWorkingSets)
    }

    @Test
    fun `week starts on monday`() {
        // 2026-03-08 is a Sunday; its week starts on 2026-03-02.
        val sunday = LocalDate.of(2026, 3, 8)
        assertEquals(LocalDate.of(2026, 3, 2), Progress.weekStart(millis(sunday), zone))
    }

    @Test
    fun `sunday session counts toward the week it ends`() {
        val sunday = LocalDate.of(2026, 3, 8)
        val data = listOf(snapshot("a", sunday, sets = listOf(set(0, 80.0, 10))))
        val volume = Progress.weeklyVolume(data, millis(sunday), zone)
        assertEquals(1, volume.totalWorkingSets)
        assertEquals(LocalDate.of(2026, 3, 2), volume.weekStart)
    }

    // ------------------------------------------------------------ history

    @Test
    fun `more reps at the same weight is highlighted`() {
        val older = LocalDate.of(2026, 3, 2)
        val newer = LocalDate.of(2026, 3, 9)
        val data = listOf(
            snapshot("old", older, sets = listOf(set(0, 80.0, 10), set(1, 80.0, 9))),
            snapshot("new", newer, sets = listOf(set(0, 80.0, 11), set(1, 80.0, 9)))
        )
        val history = Progress.buildHistory(data)
        assertEquals(2, history.size)
        val latest = history.first()
        assertTrue(latest.sets[0].moreRepsAtSameWeight)
        assertFalse(latest.sets[0].moreWeightAtSameReps)
        assertFalse(latest.sets[1].moreRepsAtSameWeight)
        assertTrue(latest.hasImprovement)
    }

    @Test
    fun `more weight for the same reps is highlighted`() {
        val older = LocalDate.of(2026, 3, 2)
        val newer = LocalDate.of(2026, 3, 9)
        val data = listOf(
            snapshot("old", older, sets = listOf(set(0, 80.0, 10))),
            snapshot("new", newer, sets = listOf(set(0, 82.5, 10)))
        )
        val latest = Progress.buildHistory(data).first()
        assertTrue(latest.sets[0].moreWeightAtSameReps)
        assertFalse(latest.sets[0].moreRepsAtSameWeight)
    }

    @Test
    fun `no highlight when nothing improved`() {
        val older = LocalDate.of(2026, 3, 2)
        val newer = LocalDate.of(2026, 3, 9)
        val data = listOf(
            snapshot("old", older, sets = listOf(set(0, 80.0, 10))),
            snapshot("new", newer, sets = listOf(set(0, 80.0, 10)))
        )
        val latest = Progress.buildHistory(data).first()
        assertFalse(latest.hasImprovement)
    }

    @Test
    fun `history only contains working completed sets`() {
        val day = LocalDate.of(2026, 3, 2)
        val data = listOf(
            snapshot(
                "a", day,
                sets = listOf(
                    set(0, 40.0, 12, SetType.WARMUP),
                    set(1, 80.0, 10),
                    set(2, 80.0, 10, completed = false)
                )
            )
        )
        val entry = Progress.buildHistory(data).first()
        assertEquals(1, entry.sets.size)
        assertEquals(80.0, entry.sets.first().weightKg, 0.001)
    }

    @Test
    fun `history is ordered newest first`() {
        val data = listOf(
            snapshot("old", LocalDate.of(2026, 3, 2), sets = listOf(set(0, 80.0, 10))),
            snapshot("new", LocalDate.of(2026, 3, 9), sets = listOf(set(0, 80.0, 10)))
        )
        val history = Progress.buildHistory(data)
        assertEquals("new", history.first().sessionId)
        assertEquals("old", history.last().sessionId)
    }

    @Test
    fun `weight increase with fewer reps is not flagged as improvement`() {
        val data = listOf(
            snapshot("old", LocalDate.of(2026, 3, 2), sets = listOf(set(0, 80.0, 10))),
            snapshot("new", LocalDate.of(2026, 3, 9), sets = listOf(set(0, 82.5, 8)))
        )
        val latest = Progress.buildHistory(data).first()
        assertFalse(latest.sets[0].moreRepsAtSameWeight)
        assertFalse(latest.sets[0].moreWeightAtSameReps)
    }
}
