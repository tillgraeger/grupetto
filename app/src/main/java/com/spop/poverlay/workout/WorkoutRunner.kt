package com.spop.poverlay.workout

import com.spop.poverlay.control.BikeControl
import com.spop.poverlay.control.ControlMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the runner needs from the bike, so the timing logic can be tested without hardware. */
interface WorkoutControl {
    /** Asks for a resistance. False while the bike has no fresh data, e.g. before the rider pedals. */
    fun setResistance(level: Int): Boolean
    /** The resistance Grupetto currently holds for the rider, or null once the knob or an app took over. */
    fun heldResistance(): Int?
    /** Hands the bike back to the rider, but only if the workout still holds it. */
    fun release()
}

/** Uses the same local Manual path as the Trainer tuning slider and the − / + shifters. */
class BikeWorkoutControl(private val bike: BikeControl) : WorkoutControl {
    override fun setResistance(level: Int) = bike.localResistance(level)
    override fun heldResistance(): Int? = bike.state.value.let {
        if (it.mode == ControlMode.Resistance && it.externalControl == null) it.targetResistance else null
    }
    override fun release() { if (heldResistance() != null) bike.stop("Workout ended") }
}

enum class WorkoutStatus { Idle, Running, Paused, Finished }

data class WorkoutRunState(
    val workout: Workout? = null,
    val status: WorkoutStatus = WorkoutStatus.Idle,
    val segmentIndex: Int = 0,
    /** Whole seconds, so the overlay redraws once per second at most. */
    val segmentElapsedSeconds: Int = 0,
    /** The rider stopped pedaling: the clock waits instead of running the segment out. */
    val waitingForPedaling: Boolean = true,
    /** The knob or a training app changed the resistance; the next segment takes over again. */
    val overridden: Boolean = false,
) {
    val active get() = status == WorkoutStatus.Running || status == WorkoutStatus.Paused
    val segment get() = workout?.segments?.getOrNull(segmentIndex)
    val nextSegment get() = workout?.segments?.getOrNull(segmentIndex + 1)
    val segmentRemainingSeconds get() = ((segment?.durationSeconds ?: 0) - segmentElapsedSeconds).coerceAtLeast(0)
    val totalRemainingSeconds get() = segmentRemainingSeconds +
        (workout?.segments?.drop(segmentIndex + 1)?.sumOf { it.durationSeconds } ?: 0)
}

/**
 * Steps through a workout and sets each segment's resistance once when it begins. The clock only
 * runs while the rider pedals. A knob turn or a training app wins for the rest of that segment;
 * Pause/Resume or the next segment hands control back to the workout.
 */
class WorkoutRunner(private val control: WorkoutControl) {
    private val mutableState = MutableStateFlow(WorkoutRunState())
    val state: StateFlow<WorkoutRunState> = mutableState.asStateFlow()

    private var elapsedMs = 0L
    private var lastTick: Long? = null
    /** The current segment's resistance has been accepted by the bike. */
    private var applied = false

    @Synchronized fun start(workout: Workout) {
        if (workout.segments.isEmpty()) return
        elapsedMs = 0
        lastTick = null
        applied = false
        mutableState.value = WorkoutRunState(workout, WorkoutStatus.Running)
    }

    @Synchronized fun pause() {
        if (state.value.status == WorkoutStatus.Running) mutableState.value = state.value.copy(status = WorkoutStatus.Paused)
    }

    /** Resuming re-applies the segment's resistance, also after a knob override. */
    @Synchronized fun resume() {
        if (state.value.status != WorkoutStatus.Paused) return
        lastTick = null
        applied = false
        mutableState.value = state.value.copy(status = WorkoutStatus.Running, overridden = false)
    }

    @Synchronized fun togglePause() = if (state.value.status == WorkoutStatus.Paused) resume() else pause()

    @Synchronized fun stop() {
        if (state.value.active) control.release()
        applied = false
        mutableState.value = WorkoutRunState()
    }

    /** Jumps to the previous (-1) or next (+1) segment; skipping past the last one ends the workout. */
    @Synchronized fun skip(delta: Int) {
        val current = state.value
        val workout = current.workout ?: return
        if (!current.active) return
        val index = current.segmentIndex + delta
        if (index >= workout.segments.size) { finish(); return }
        enterSegment(index.coerceAtLeast(0))
        if (current.status == WorkoutStatus.Running) apply(pedaling = !current.waitingForPedaling)
    }

    /** Called about twice a second with the latest cadence. */
    @Synchronized fun tick(now: Long, cadence: Float) {
        val previous = lastTick
        lastTick = now
        if (state.value.status != WorkoutStatus.Running) return
        val pedaling = cadence >= PEDALING_RPM
        if (pedaling && previous != null) elapsedMs += (now - previous).coerceIn(0L, MAX_TICK_GAP_MS)
        val workout = state.value.workout ?: return
        while (elapsedMs >= (state.value.segment?.durationSeconds ?: 0) * 1000L) {
            val overflow = elapsedMs - state.value.segment!!.durationSeconds * 1000L
            if (state.value.segmentIndex + 1 >= workout.segments.size) { finish(); return }
            enterSegment(state.value.segmentIndex + 1)
            elapsedMs = overflow
        }
        apply(pedaling)
        mutableState.value = state.value.copy(
            segmentElapsedSeconds = (elapsedMs / 1000).toInt(),
            waitingForPedaling = !pedaling,
        )
    }

    private fun enterSegment(index: Int) {
        elapsedMs = 0
        applied = false
        mutableState.value = state.value.copy(segmentIndex = index, segmentElapsedSeconds = 0, overridden = false)
    }

    private fun apply(pedaling: Boolean) {
        val segment = state.value.segment ?: return
        if (state.value.overridden) return
        if (applied) {
            if (control.heldResistance() == null) {
                // Lost while pedaling: the rider or an app chose something else, so keep out of the way.
                // Lost while stopped: data went stale, so try again once the rider pedals.
                if (pedaling) mutableState.value = state.value.copy(overridden = true) else applied = false
            }
            return
        }
        applied = control.setResistance(segment.resistance)
    }

    private fun finish() {
        control.release()
        applied = false
        mutableState.value = state.value.copy(status = WorkoutStatus.Finished,
            segmentElapsedSeconds = state.value.segment?.durationSeconds ?: 0)
    }

    companion object {
        const val PEDALING_RPM = 20f
        /** A late tick (sleeping device, paused coroutine) must not skip a segment. */
        const val MAX_TICK_GAP_MS = 2_000L
    }
}
