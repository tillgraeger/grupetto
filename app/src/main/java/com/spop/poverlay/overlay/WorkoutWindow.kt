package com.spop.poverlay.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.spop.poverlay.Appearance
import com.spop.poverlay.ui.theme.overlayAppearance
import com.spop.poverlay.util.disableAnimations
import com.spop.poverlay.workout.WorkoutRunState
import com.spop.poverlay.workout.WorkoutStatus
import com.spop.poverlay.workout.formatWorkoutTime
import com.spop.poverlay.workout.workoutStatusText
import kotlin.math.roundToInt

/**
 * A small window at the bottom centre, between the shift buttons, so the workout stays visible
 * over another app. Tapping it pauses or resumes. Built like [FixedShifterWindows].
 */
internal class WorkoutWindow(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val savedStateOwner: SavedStateRegistryOwner,
    private val onTap: () -> Unit,
) : AutoCloseable {
    private val manager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var window: ComposeView? = null
    private var run by mutableStateOf(WorkoutRunState())
    private var appearance by mutableStateOf(Appearance())
    private val observer = LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_PAUSE) hide()
        if (event == Lifecycle.Event.ON_DESTROY) close()
    }

    init { owner.lifecycle.addObserver(observer) }

    fun update(shown: Boolean, run: WorkoutRunState, appearance: Appearance) {
        this.run = run
        this.appearance = appearance
        if (!shown || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
            (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(context))) {
            hide()
            return
        }
        if (window != null) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_SYSTEM_ALERT,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (BottomMarginDp * context.resources.displayMetrics.density).roundToInt()
            title = "Grupetto workout"
            disableAnimations()
        }
        val view = ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(savedStateOwner)
            setContent { WorkoutBar(this@WorkoutWindow.run, Modifier.overlayAppearance(this@WorkoutWindow.appearance), onTap) }
        }
        manager.addView(view, params)
        window = view
    }

    private fun hide() {
        window?.let {
            manager.removeViewImmediate(it)
            it.disposeComposition()
        }
        window = null
    }

    override fun close() {
        hide()
        owner.lifecycle.removeObserver(observer)
    }

    private companion object { const val BottomMarginDp = 12 }
}

@Composable
private fun WorkoutBar(run: WorkoutRunState, modifier: Modifier, onTap: () -> Unit) {
    val segment = run.segment ?: return
    val total = run.workout?.segments?.size ?: 0
    val attention = run.status != WorkoutStatus.Running || run.overridden || run.waitingForPedaling
    Row(modifier
        .background(Color(0xE6101820), RoundedCornerShape(14.dp))
        .border(2.dp, if (attention) Color(0xFFFBBF24) else Color(0xFF91FFE0), RoundedCornerShape(14.dp))
        .clickable(onClick = onTap)
        .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(formatWorkoutTime(run.segmentRemainingSeconds), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("${run.segmentIndex + 1}/$total", color = Color(0xFF9EAEC0), fontSize = 12.sp)
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text("Resistance ${segment.resistance}" + (segment.cadenceLabel?.let { " · $it" } ?: ""),
                color = Color(0xFFB7F7DF), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            val detail = if (run.status == WorkoutStatus.Running && !run.overridden && !run.waitingForPedaling)
                run.nextSegment?.let { "Next: ${it.resistance}" + (it.cadenceLabel?.let { c -> " · $c" } ?: "") } ?: "Last segment"
            else workoutStatusText(run)
            Text(detail, color = if (attention) Color(0xFFFBBF24) else Color(0xFF9EAEC0), fontSize = 14.sp)
        }
    }
}
