package com.spop.poverlay.workout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutRunnerTest {
    private class FakeControl : WorkoutControl {
        var fresh = true
        var held: Int? = null
        val writes = mutableListOf<Int>()
        var releases = 0
        override fun setResistance(level: Int): Boolean {
            if (!fresh) return false
            writes += level
            held = level
            return true
        }
        override fun heldResistance() = held
        override fun release() { if (held != null) releases++; held = null }
    }

    private val workout = Workout("w", "Test", listOf(
        WorkoutSegment(60, 30, 80, 85),
        WorkoutSegment(30, 50),
        WorkoutSegment(60, 20),
    ))

    /** Ticks every 500 ms for [seconds] at the given cadence, starting at [from]. */
    private fun WorkoutRunner.ride(from: Long, seconds: Int, cadence: Float = 85f): Long {
        var now = from
        repeat(seconds * 2) { tick(now, cadence); now += 500 }
        return now
    }

    @Test
    fun appliesEachSegmentOnceAndAdvancesWhilePedaling() {
        val control = FakeControl()
        val runner = WorkoutRunner(control)
        runner.start(workout)
        var now = runner.ride(0, 30)
        assertEquals(listOf(30), control.writes)
        assertEquals(0, runner.state.value.segmentIndex)
        assertEquals(31, runner.state.value.segmentRemainingSeconds) // the first tick only starts the clock
        now = runner.ride(now, 31)
        assertEquals(1, runner.state.value.segmentIndex)
        assertEquals(listOf(30, 50), control.writes)
        runner.ride(now, 30)
        assertEquals(listOf(30, 50, 20), control.writes)
    }

    @Test
    fun clockWaitsWhileTheRiderStops() {
        val runner = WorkoutRunner(FakeControl())
        runner.start(workout)
        var now = runner.ride(0, 10)
        now = runner.ride(now, 120, cadence = 0f)
        assertTrue(runner.state.value.waitingForPedaling)
        assertEquals(0, runner.state.value.segmentIndex)
        runner.ride(now, 5)
        assertFalse(runner.state.value.waitingForPedaling)
        assertEquals(0, runner.state.value.segmentIndex)
    }

    @Test
    fun retriesUntilTheBikeHasFreshData() {
        val control = FakeControl().apply { fresh = false }
        val runner = WorkoutRunner(control)
        runner.start(workout)
        val now = runner.ride(0, 3, cadence = 0f)
        assertTrue(control.writes.isEmpty())
        control.fresh = true
        runner.ride(now, 1)
        assertEquals(listOf(30), control.writes)
    }

    @Test
    fun knobOverrideWinsUntilTheNextSegment() {
        val control = FakeControl()
        val runner = WorkoutRunner(control)
        runner.start(workout)
        var now = runner.ride(0, 5)
        control.held = null // knob turned: BikeControl stopped
        now = runner.ride(now, 5)
        assertTrue(runner.state.value.overridden)
        assertEquals(listOf(30), control.writes)
        runner.ride(now, 55)
        assertEquals(1, runner.state.value.segmentIndex)
        assertFalse(runner.state.value.overridden)
        assertEquals(listOf(30, 50), control.writes)
    }

    @Test
    fun resumeTakesControlBackAfterAnOverride() {
        val control = FakeControl()
        val runner = WorkoutRunner(control)
        runner.start(workout)
        var now = runner.ride(0, 5)
        control.held = null
        now = runner.ride(now, 2)
        runner.pause()
        now = runner.ride(now, 10)
        assertEquals(WorkoutStatus.Paused, runner.state.value.status)
        runner.resume()
        runner.ride(now, 1)
        assertFalse(runner.state.value.overridden)
        assertEquals(listOf(30, 30), control.writes)
    }

    @Test
    fun pausedClockDoesNotRun() {
        val runner = WorkoutRunner(FakeControl())
        runner.start(workout)
        var now = runner.ride(0, 10)
        val before = runner.state.value.segmentElapsedSeconds
        runner.pause()
        now = runner.ride(now, 30)
        assertEquals(before, runner.state.value.segmentElapsedSeconds)
        runner.resume()
        runner.ride(now, 2)
        assertTrue(runner.state.value.segmentElapsedSeconds > before)
    }

    @Test
    fun finishingReleasesTheBike() {
        val control = FakeControl()
        val runner = WorkoutRunner(control)
        runner.start(workout)
        runner.ride(0, 151)
        assertEquals(WorkoutStatus.Finished, runner.state.value.status)
        assertEquals(1, control.releases)
        assertNull(control.held)
    }

    @Test
    fun skipMovesBetweenSegmentsAndPastTheEndFinishes() {
        val control = FakeControl()
        val runner = WorkoutRunner(control)
        runner.start(workout)
        runner.ride(0, 1)
        runner.skip(1)
        assertEquals(1, runner.state.value.segmentIndex)
        assertEquals(50, control.held)
        runner.skip(-5)
        assertEquals(0, runner.state.value.segmentIndex)
        runner.skip(1); runner.skip(1); runner.skip(1)
        assertEquals(WorkoutStatus.Finished, runner.state.value.status)
    }

    @Test
    fun aLateTickCannotSkipASegment() {
        val runner = WorkoutRunner(FakeControl())
        runner.start(workout)
        runner.tick(0, 85f)
        runner.tick(10 * 60_000L, 85f)
        assertEquals(0, runner.state.value.segmentIndex)
        assertEquals(2, runner.state.value.segmentElapsedSeconds)
    }

    @Test
    fun stopReleasesAndResets() {
        val control = FakeControl()
        val runner = WorkoutRunner(control)
        runner.start(workout)
        runner.ride(0, 2)
        runner.stop()
        assertEquals(WorkoutStatus.Idle, runner.state.value.status)
        assertEquals(1, control.releases)
    }
}
