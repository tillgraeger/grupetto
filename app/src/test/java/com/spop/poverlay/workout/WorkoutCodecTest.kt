package com.spop.poverlay.workout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutCodecTest {
    @Test
    fun roundTripsWorkouts() {
        val workouts = DefaultWorkouts + Workout("b", "Intervals", listOf(WorkoutSegment(30, 70), WorkoutSegment(90, 25, 95, null)))
        assertEquals(workouts, WorkoutCodec.decode(WorkoutCodec.encode(workouts)))
    }

    @Test
    fun namesCannotBreakTheFormat() {
        val decoded = WorkoutCodec.decode(WorkoutCodec.encode(listOf(Workout("a", "Tab\there\nnew line", listOf(WorkoutSegment(60, 30))))))
        assertEquals("Tab here new line", decoded.single().name)
    }

    @Test
    fun skipsDamagedLinesAndClampsValues() {
        val decoded = WorkoutCodec.decode("broken\na\tOk\t5,140,0,300|x\nb\tEmpty\t")
        val segment = decoded.single().segments.single()
        assertEquals(WorkoutSegment.MIN_SECONDS, segment.durationSeconds)
        assertEquals(100, segment.resistance)
        assertNull(segment.cadenceLow)
        assertEquals(WorkoutSegment.MAX_CADENCE, segment.cadenceHigh)
    }

    @Test
    fun emptyStorageIsAnEmptyList() {
        assertTrue(WorkoutCodec.decode("").isEmpty())
        assertTrue(WorkoutCodec.decode(null).isEmpty())
    }

    @Test
    fun formatsTimesAndCadence() {
        assertEquals("4:05", formatWorkoutTime(245))
        assertEquals("1:00:00", formatWorkoutTime(3600))
        assertEquals("80–85 rpm", WorkoutSegment(60, 30, 85, 80).cadenceLabel)
        assertEquals("90 rpm", WorkoutSegment(60, 30, null, 90).cadenceLabel)
        assertNull(WorkoutSegment(60, 30).cadenceLabel)
    }
}
