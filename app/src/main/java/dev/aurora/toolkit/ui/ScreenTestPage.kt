package dev.aurora.toolkit.ui

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

private val colors = listOf(
    Color.White, Color.Black, Color.Red, Color.Green, Color.Blue,
    Color.Cyan, Color.Magenta, Color.Yellow, Color.Gray
)

private enum class ScreenTestMode { PIXELS, TOUCH }

@Composable
fun ScreenTestPage() {
    var mode by remember { mutableStateOf<ScreenTestMode?>(null) }
    var showTouchControls by remember { mutableStateOf(true) }
    PageColumn("Screen Test", "Check your display and touchscreen") {
        GlassCard(title = "Stuck Pixels & Burn-in") {
            Text("Cycle through solid colors to check for dead pixels and burn-in.")
            SiteButton("Start Stuck Pixel Test", { mode = ScreenTestMode.PIXELS })
        }
        GlassCard(title = "Touch & Multi-touch") {
            Text("Draw with one or more fingers. Marks stay until you clear or exit the test.")
            SiteButton("Start Touch Test", { mode = ScreenTestMode.TOUCH })
        }
    }

    mode?.let { active ->
        val exit = { mode = null; showTouchControls = true }
        Dialog(
            onDismissRequest = {
                if (active == ScreenTestMode.TOUCH && !showTouchControls) showTouchControls = true
                else exit()
            },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            val view = LocalView.current
            DisposableEffect(view) {
                val window = (view.parent as? DialogWindowProvider)?.window
                window?.let {
                    // Dialog windows need an explicit cutout mode even when their decor fits no insets.
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                        } else {
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                        }
                        it.attributes = it.attributes.apply { layoutInDisplayCutoutMode = mode }
                    }
                    val controller = WindowCompat.getInsetsController(it, it.decorView)
                    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                }
                view.keepScreenOn = true
                onDispose { view.keepScreenOn = false }
            }
            when (active) {
                ScreenTestMode.PIXELS -> StuckPixelTestView(exit)
                ScreenTestMode.TOUCH -> TouchTestView(showTouchControls, { showTouchControls = false }, exit)
            }
        }
    }
}

@Composable
private fun StuckPixelTestView(onExit: () -> Unit) {
    var colorIndex by remember { mutableIntStateOf(0) }
    var showControls by remember { mutableStateOf(true) }

    Box(Modifier.fillMaxSize().background(colors[colorIndex])) {
        // Keep the gesture target behind the buttons so it cannot intercept Exit.
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(
                onTap = { colorIndex = (colorIndex + 1) % colors.size },
                onLongPress = { showControls = !showControls }
            )
        })
        if (showControls) {
            TestControls(Modifier.align(Alignment.TopCenter)) {
                Text("Color ${colorIndex + 1} of ${colors.size}", color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SiteButton("Next", { colorIndex = (colorIndex + 1) % colors.size })
                    SiteButton("Hide", { showControls = false })
                    SiteButton("Exit", onExit)
                }
                Text("Long press to show or hide controls.", style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}

private class TouchTrace(start: Offset) {
    val path = Path().apply { moveTo(start.x, start.y) }
    var end = start
        private set

    fun extend(point: Offset) {
        if (point == end) return
        path.lineTo(point.x, point.y)
        end = point
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TouchTestView(showControls: Boolean, onHideControls: () -> Unit, onExit: () -> Unit) {
    val traces = remember { mutableListOf<TouchTrace>() }
    val active = remember { mutableMapOf<PointerId, TouchTrace>() }
    var revision by remember { mutableIntStateOf(0) }
    var activeCount by remember { mutableIntStateOf(0) }

    Box(Modifier.fillMaxSize().background(Color(0xFF0F172A))) {
        Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    for (change in event.changes) {
                        if (change.isConsumed) {
                            if (!change.pressed) active.remove(change.id)
                            continue
                        }
                        val trace = active[change.id]
                        if (trace != null) {
                            change.historical.forEach { trace.extend(it.position) }
                            trace.extend(change.position)
                        } else if (change.pressed) {
                            val newTrace = TouchTrace(change.position)
                            active[change.id] = newTrace
                            traces.add(newTrace)
                        }
                        if (!change.pressed) active.remove(change.id)
                    }
                    activeCount = active.size
                    revision++
                }
            }
        }) {
            // Invalidate drawing when a trace is edited without reallocating its path.
            @Suppress("UNUSED_VARIABLE") val drawingRevision = revision
            val step = 64.dp.toPx()
            var x = step
            while (x < size.width) {
                drawLine(Color(0x22FFFFFF), Offset(x, 0f), Offset(x, size.height), 1f)
                x += step
            }
            var y = step
            while (y < size.height) {
                drawLine(Color(0x22FFFFFF), Offset(0f, y), Offset(size.width, y), 1f)
                y += step
            }
            traces.forEach { trace ->
                drawPath(trace.path, Color(0xFF60A5FA), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawCircle(Color(0xFF93C5FD), radius = 5.dp.toPx(), center = trace.end)
            }
        }
        if (showControls) {
            TestControls(Modifier.align(Alignment.TopCenter)) {
                Text("Active touches: $activeCount", color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SiteButton("Clear", {
                        traces.clear()
                        active.clear()
                        activeCount = 0
                        revision++
                    })
                    SiteButton("Hide", onHideControls)
                    SiteButton("Exit", onExit)
                }
                Text("Android Back brings back hidden controls.", style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}

@Composable
private fun TestControls(modifier: Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier.safeDrawingPadding().padding(8.dp).clip(shape())
            .background(Color.Black.copy(alpha = 0.8f)).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = content
    )
}
