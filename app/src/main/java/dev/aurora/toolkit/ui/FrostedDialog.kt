package dev.aurora.toolkit.ui

import android.os.Build
import android.view.WindowManager
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import dev.aurora.toolkit.data.ThemeName
import java.util.function.Consumer

@Composable
internal fun FrostedAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    shape: Shape = shape(),
    containerColor: Color = MaterialTheme.colorScheme.surface,
    titleContentColor: Color = MaterialTheme.colorScheme.onSurface,
    textContentColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(WindowManager::class.java) }
    var blurSupported by remember(manager) {
        mutableStateOf(Build.VERSION.SDK_INT >= 31 && manager?.isCrossWindowBlurEnabled == true)
    }
    DisposableEffect(manager) {
        if (Build.VERSION.SDK_INT >= 31 && manager != null) {
            val listener = Consumer<Boolean> { enabled -> blurSupported = enabled }
            manager.addCrossWindowBlurEnabledListener(context.mainExecutor, listener)
            onDispose { manager.removeCrossWindowBlurEnabledListener(listener) }
        } else onDispose { }
    }
    val flat = LocalThemeName.current in setOf(ThemeName.HOLO, ThemeName.METRO)
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        shape = shape,
        containerColor = if (blurSupported && !flat) containerColor.copy(alpha = 0.90f) else containerColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        title = {
            BlurDialogWindow(blurSupported)
            title()
        },
        text = text
    )
}

@Composable
private fun BlurDialogWindow(enabled: Boolean) {
    val view = LocalView.current
    val radius = with(LocalDensity.current) { 32.dp.roundToPx() }
    val window = remember(view) {
        generateSequence(view.parent) { it.parent }
            .filterIsInstance<DialogWindowProvider>().firstOrNull()?.window
    }
    DisposableEffect(window, enabled, radius) {
        if (window == null) return@DisposableEffect onDispose { }
        val previous = window.attributes
        val blurFlags = WindowManager.LayoutParams.FLAG_DIM_BEHIND or
            (if (Build.VERSION.SDK_INT >= 31) WindowManager.LayoutParams.FLAG_BLUR_BEHIND else 0)
        val oldFlags = previous.flags and blurFlags
        val oldDim = previous.dimAmount
        val oldBlur = if (Build.VERSION.SDK_INT >= 31) previous.blurBehindRadius else 0
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        if (Build.VERSION.SDK_INT >= 31) {
            if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        }
        window.attributes = window.attributes.apply {
            dimAmount = if (enabled) 0.32f else 0.58f
            if (Build.VERSION.SDK_INT >= 31) blurBehindRadius = if (enabled) radius else 0
        }
        onDispose {
            window.attributes = window.attributes.apply {
                dimAmount = oldDim
                flags = (flags and blurFlags.inv()) or oldFlags
                if (Build.VERSION.SDK_INT >= 31) blurBehindRadius = oldBlur
            }
        }
    }
}
