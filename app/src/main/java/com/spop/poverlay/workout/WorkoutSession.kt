package com.spop.poverlay.workout

import android.content.SharedPreferences
import android.os.SystemClock
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * App-wide owner of the saved workouts and the running one. It lives in the Application, so a
 * workout keeps going when settings close and the overlay sits on top of another app.
 */
class WorkoutSession(
    private val preferences: SharedPreferences,
    private val cadence: Flow<Float>,
    control: WorkoutControl,
    private val scope: CoroutineScope,
) {
    private val runner = WorkoutRunner(control)
    val state: StateFlow<WorkoutRunState> = runner.state

    private val mutableWorkouts = MutableStateFlow(load())
    val workouts: StateFlow<List<Workout>> = mutableWorkouts.asStateFlow()

    /** Only runs while a workout is active: no polling during normal rides. */
    private var job: Job? = null
    /** Written by the cadence collector, read by the tick loop. */
    @Volatile private var latestCadence = 0f

    fun start(workout: Workout) {
        runner.start(workout)
        job?.cancel()
        latestCadence = 0f
        job = scope.launch {
            val reader = launch { cadence.collect { latestCadence = it } }
            while (isActive && runner.state.value.active) {
                runner.tick(SystemClock.elapsedRealtime(), latestCadence)
                delay(TICK_MS)
            }
            reader.cancel()
        }
    }

    fun togglePause() = runner.togglePause()
    fun skip(delta: Int) = runner.skip(delta)

    fun stop() {
        job?.cancel()
        job = null
        runner.stop()
    }

    fun newWorkout() = Workout(UUID.randomUUID().toString(), "My workout", listOf(WorkoutSegment(5 * 60, 30, 85, 90)))

    fun save(workout: Workout) {
        val cleaned = workout.copy(name = workout.name.trim().ifBlank { "Workout" },
            segments = workout.segments.map { it.normalized() })
        if (cleaned.segments.isEmpty()) return
        val list = workouts.value
        val index = list.indexOfFirst { it.id == cleaned.id }
        persist(if (index >= 0) list.toMutableList().also { it[index] = cleaned } else list + cleaned)
    }

    fun delete(id: String) = persist(workouts.value.filterNot { it.id == id })

    private fun load(): List<Workout> {
        val stored = preferences.getString(KEY, null) ?: return DefaultWorkouts
        return WorkoutCodec.decode(stored)
    }

    private fun persist(list: List<Workout>) {
        mutableWorkouts.value = list
        val text = WorkoutCodec.encode(list)
        // apply() writes on a background thread.
        preferences.edit { putString(KEY, text) }
    }

    companion object {
        const val PREFERENCES = "workouts"
        private const val KEY = "workouts"
        private const val TICK_MS = 500L
    }
}
