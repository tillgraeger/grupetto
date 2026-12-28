package com.spop.poverlay.workout

import com.spop.poverlay.OverlayItem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutOverlayItemTest {
    @Test
    fun workoutIsListedOnlyWhereWorkoutsCanRun() {
        assertTrue(OverlayItem.Workout in OverlayItem.forDevice(isTread = false, hasFlywheelEstimate = false, hasWorkouts = true))
        assertFalse(OverlayItem.Workout in OverlayItem.forDevice(isTread = false, hasFlywheelEstimate = false))
        assertFalse(OverlayItem.Workout in OverlayItem.forDevice(isTread = true, hasFlywheelEstimate = false, hasWorkouts = true))
    }

    @Test
    fun workoutIsShownByDefault() {
        assertTrue(OverlayItem.Workout in OverlayItem.defaults)
    }
}
