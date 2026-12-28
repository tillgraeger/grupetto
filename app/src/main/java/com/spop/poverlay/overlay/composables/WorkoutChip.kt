package com.spop.poverlay.overlay.composables

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spop.poverlay.workout.WorkoutRunState
import com.spop.poverlay.workout.WorkoutStatus
import com.spop.poverlay.workout.formatWorkoutTime
import kotlinx.coroutines.flow.StateFlow

private val WorkoutGreen = Color(0xFFB7F7DF)
private val WorkoutAmber = Color(0xFFFBBF24)

/**
 * The running workout as a chip on the overlay bar, like the flywheel chip: it collects its own
 * state, so the once-a-second countdown redraws the chip alone. Nothing shows without an active
 * workout. A tap pauses or resumes.
 */
@Composable
internal fun WorkoutChip(state: StateFlow<WorkoutRunState>, onTap: () -> Unit, leadingSpace: Boolean = true) {
    val run by state.collectAsState()
    if (!run.active) return
    val segment = run.segment ?: return
    val tap by rememberUpdatedState(onTap)
    val attention = run.status != WorkoutStatus.Running || run.overridden || run.waitingForPedaling
    val total = run.workout?.segments?.size ?: 0
    val detail = when {
        run.status == WorkoutStatus.Paused -> "Paused · tap to resume"
        run.overridden -> "Knob · back next segment"
        run.waitingForPedaling -> "Pedal to continue"
        else -> listOfNotNull(segment.cadenceLabel,
            run.nextSegment?.let { "next ${it.resistance}" } ?: "last").joinToString(" · ")
    }
    if (leadingSpace) Spacer(Modifier.width(6.dp))
    Row(
        Modifier
            .background(Color(0x4052728F), RoundedCornerShape(6.dp))
            .border(1.dp, if (attention) WorkoutAmber else Color.Transparent, RoundedCornerShape(6.dp))
            .pointerInput(Unit) { detectTapGestures(onTap = { tap() }) }
            .semantics { contentDescription = "Workout segment ${run.segmentIndex + 1} of $total. Tap to pause or resume." }
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(formatWorkoutTime(run.segmentRemainingSeconds), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Column {
            Text("R ${segment.resistance} · ${run.segmentIndex + 1}/$total", color = WorkoutGreen, fontSize = 13.sp,
                fontWeight = FontWeight.Bold, maxLines = 1)
            Text(detail, color = if (attention) WorkoutAmber else Color.LightGray, fontSize = 11.sp, maxLines = 1)
        }
    }
}
