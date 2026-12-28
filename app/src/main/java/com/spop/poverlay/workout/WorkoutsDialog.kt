package com.spop.poverlay.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spop.poverlay.SettingSlider
import com.spop.poverlay.SettingsDialog
import kotlin.math.roundToInt

private val Muted = Color(0xFF9EAEC0)
private val Accent = Color(0xFFB7F7DF)
private val CardColor = Color(0xFF243242)

/** Lists saved workouts, starts them and edits them. The running workout is controlled at the top. */
@Composable
internal fun WorkoutsDialog(session: WorkoutSession, onStarted: () -> Unit, onDismiss: () -> Unit) {
    val run by session.state.collectAsState()
    val workouts by session.workouts.collectAsState()
    var editing by remember { mutableStateOf<Workout?>(null) }
    var deleting by remember { mutableStateOf<Workout?>(null) }

    val draft = editing
    SettingsDialog(if (draft == null) "Workouts" else "Edit workout", { if (draft != null) editing = null else onDismiss() },
        scrollable = true) {
        if (draft != null) {
            WorkoutEditor(draft, { editing = it }, { session.save(it); editing = null }, { editing = null })
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (run.workout != null && run.status != WorkoutStatus.Idle) RunningWorkoutCard(run, session)
                workouts.forEach { workout ->
                    WorkoutRow(workout, startEnabled = !run.active,
                        onStart = { session.start(workout); onStarted() },
                        onEdit = { editing = workout },
                        onDelete = { deleting = workout })
                }
                if (workouts.isEmpty()) Text("No workouts yet.", color = Muted)
                OutlinedButton({ editing = session.newWorkout() }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("New workout")
                }
                Text("Grupetto sets each segment's resistance when it starts. The clock runs only while you pedal. " +
                    "Turning the knob or connecting a training app takes over until the next segment; Pause and Resume hands control back.",
                    fontSize = 13.sp, color = Muted)
            }
        }
    }

    deleting?.let { workout ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete \"${workout.name}\"?") },
            confirmButton = { TextButton({ session.delete(workout.id); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun RunningWorkoutCard(run: WorkoutRunState, session: WorkoutSession) {
    val segment = run.segment ?: return
    val total = run.workout?.segments?.size ?: 0
    Column(Modifier.fillMaxWidth().background(CardColor, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(run.workout?.name.orEmpty(), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(workoutStatusText(run), color = Accent, fontSize = 14.sp)
        Text("Segment ${run.segmentIndex + 1} of $total · Resistance ${segment.resistance}" +
            (segment.cadenceLabel?.let { " · $it" } ?: ""), fontSize = 15.sp)
        Text("${formatWorkoutTime(run.segmentRemainingSeconds)} left in segment · " +
            "${formatWorkoutTime(run.totalRemainingSeconds)} left in total", fontSize = 15.sp)
        run.nextSegment?.let { next ->
            Text("Next: resistance ${next.resistance}" + (next.cadenceLabel?.let { " · $it" } ?: ""), color = Muted, fontSize = 14.sp)
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (run.active) {
                OutlinedButton({ session.skip(-1) }, Modifier.weight(1f)) { Text("Previous") }
                Button({ session.togglePause() }, Modifier.weight(1f)) {
                    Text(if (run.status == WorkoutStatus.Paused) "Resume" else "Pause")
                }
                OutlinedButton({ session.skip(1) }, Modifier.weight(1f)) { Text("Next") }
            }
            OutlinedButton(session::stop, Modifier.weight(1f)) { Text(if (run.active) "Stop" else "Close") }
        }
    }
}

internal fun workoutStatusText(run: WorkoutRunState) = when {
    run.status == WorkoutStatus.Finished -> "Finished. Resistance is yours again."
    run.status == WorkoutStatus.Paused -> "Paused"
    run.overridden -> "Resistance changed by hand. The next segment takes over again."
    run.waitingForPedaling -> "Pedal to continue"
    else -> "Running"
}

@Composable
private fun WorkoutRow(workout: Workout, startEnabled: Boolean, onStart: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(CardColor, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(workout.name, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("${formatWorkoutTime(workout.totalSeconds)} · ${workout.segments.size} segments", fontSize = 13.sp, color = Muted)
        }
        TextButton(onDelete) { Text("Delete") }
        TextButton(onEdit) { Text("Edit") }
        Button(onStart, Modifier.heightIn(min = 44.dp), enabled = startEnabled) { Text("Start") }
    }
}

@Composable
private fun WorkoutEditor(draft: Workout, onChange: (Workout) -> Unit, onSave: (Workout) -> Unit, onCancel: () -> Unit) {
    fun update(index: Int, segment: WorkoutSegment) =
        onChange(draft.copy(segments = draft.segments.toMutableList().also { it[index] = segment }))
    fun move(index: Int, to: Int) {
        if (to !in draft.segments.indices) return
        onChange(draft.copy(segments = draft.segments.toMutableList().also { it.add(to, it.removeAt(index)) }))
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(draft.name, { onChange(draft.copy(name = it.take(60))) }, Modifier.fillMaxWidth(),
            label = { Text("Name") }, singleLine = true)
        Text("Total ${formatWorkoutTime(draft.totalSeconds)} · ${draft.segments.size} segments", color = Accent, fontSize = 14.sp)
        draft.segments.forEachIndexed { index, segment ->
            Column(Modifier.fillMaxWidth().background(CardColor, RoundedCornerShape(14.dp)).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Segment ${index + 1}", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    TextButton({ move(index, index - 1) }, enabled = index > 0) { Text("Up") }
                    TextButton({ move(index, index + 1) }, enabled = index < draft.segments.lastIndex) { Text("Down") }
                    TextButton({ onChange(draft.copy(segments = draft.segments.toMutableList().also { it.add(index + 1, segment) })) }) {
                        Text("Copy")
                    }
                    TextButton({ onChange(draft.copy(segments = draft.segments.filterIndexed { i, _ -> i != index })) },
                        enabled = draft.segments.size > 1) { Text("Remove") }
                }
                val seconds = segment.durationSeconds.coerceIn(DURATION_STEP, MAX_SLIDER_SECONDS)
                SettingSlider("Duration", formatWorkoutTime(segment.durationSeconds), seconds.toFloat(),
                    DURATION_STEP.toFloat()..MAX_SLIDER_SECONDS.toFloat(), MAX_SLIDER_SECONDS / DURATION_STEP - 2) {
                    update(index, segment.copy(durationSeconds = (it / DURATION_STEP).roundToInt() * DURATION_STEP))
                }
                SettingSlider("Resistance", "${segment.resistance}", segment.resistance.toFloat(), 0f..100f, 99) {
                    update(index, segment.copy(resistance = it.roundToInt()))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CadenceStepper("Cadence from", segment.cadenceLow, Modifier.weight(1f)) { update(index, segment.copy(cadenceLow = it)) }
                    CadenceStepper("to", segment.cadenceHigh, Modifier.weight(1f)) { update(index, segment.copy(cadenceHigh = it)) }
                }
            }
        }
        OutlinedButton({
            val last = draft.segments.lastOrNull() ?: WorkoutSegment(5 * 60, 30)
            onChange(draft.copy(segments = draft.segments + last))
        }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Add segment") }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onCancel, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Cancel") }
            Button({ onSave(draft) }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = draft.segments.isNotEmpty()) { Text("Save") }
        }
    }
}

/** 0 means no cadence target. */
@Composable
private fun CadenceStepper(label: String, value: Int?, modifier: Modifier, onChange: (Int?) -> Unit) {
    val current = value ?: 0
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 15.sp)
        OutlinedButton({ onChange((current - CADENCE_STEP).takeIf { it > 0 }) }, enabled = current > 0) { Text("−") }
        Text(if (current > 0) "$current rpm" else "off", Modifier.width(76.dp).padding(horizontal = 4.dp),
            color = Accent, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        OutlinedButton({ onChange((if (current == 0) DEFAULT_CADENCE else current + CADENCE_STEP).coerceAtMost(WorkoutSegment.MAX_CADENCE)) }) {
            Text("+")
        }
    }
}

private const val DURATION_STEP = 30
private const val MAX_SLIDER_SECONDS = 60 * 60
private const val CADENCE_STEP = 5
private const val DEFAULT_CADENCE = 80
